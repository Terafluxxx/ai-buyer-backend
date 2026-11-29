package ru.aibuyer.mvp.analytics;

import com.fasterxml.jackson.databind.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:analytics;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USER:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}",
        "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.auth.attempt-limit=1000"})
@AutoConfigureMockMvc
class AnalyticsIntegrationTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired AnalyticsWorker worker;
    private String auth() throws Exception {
        var body=Map.of("companyName","Shop","name","Buyer","email",UUID.randomUUID()+"@example.com","password","Password123");
        return "Bearer "+response(post("/api/v1/auth/register"),body,201).get("accessToken").asText();
    }
    private JsonNode response(MockHttpServletRequestBuilder req,Object body,int status) throws Exception {
        if (body!=null) req.contentType("application/json").content(json.writeValueAsBytes(body));
        var result=http.perform(req).andExpect(status().is(status)).andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray());
    }
    private String product(String auth,String sku) throws Exception {
        return response(post("/api/v1/products").header("Authorization",auth),Map.of("name",sku,"sku",sku),201).get("id").asText();
    }
    private JsonNode start(String auth,String key) throws Exception {
        return response(post("/api/v1/analytics/recalculations").header("Authorization",auth).header("Idempotency-Key",key),null,202);
    }
    private JsonNode read(String auth,String path,int code) throws Exception {
        return response(get("/api/v1"+path).header("Authorization",auth),null,code);
    }
    @Test void recommendationsAndDashboardUseOneSnapshot() throws Exception {
        String auth=auth(), productId=product(auth,"Tea"), path="/api/v1/products/"+productId;
        read(auth,"/dashboard",409);
        var supplier=response(post("/api/v1/suppliers").header("Authorization",auth),Map.of("name","Supplier"),201).get("id").asText();
        response(put("/api/v1/suppliers/"+supplier+"/products/"+productId).header("Authorization",auth),
                Map.of("price","100.00","deliveryDays",7,"minOrder",20,"version",0),200);
        response(patch(path).header("Authorization",auth),Map.of("version",1,"preferredSupplierId",supplier),200);
        response(put(path+"/inventory").header("Authorization",auth),Map.of("version",1,"quantity",10),200);
        LocalDate day=AnalyticsService.today();
        response(put(path+"/sales/"+day.minusDays(30)).header("Authorization",auth),Map.of("version",0,"quantity",60),200);
        response(put(path+"/sales/"+day).header("Authorization",auth),Map.of("version",0,"quantity",500),200);
        product(auth,"Coffee");
        String key=UUID.randomUUID().toString();
        JsonNode accepted=start(auth,key);
        assertEquals(accepted.get("id"),start(auth,UUID.randomUUID().toString()).get("id"));
        worker.poll();
        assertEquals(accepted,start(auth,key));
        var dash=read(auth,"/dashboard",200);
        assertEquals(2,dash.get("totalProducts").asInt());
        assertEquals(1,dash.get("potentialStockouts").asInt());
        assertEquals("6400.00",dash.get("recommendedBudget").asText());
        var rec=dash.at("/recommendations/0");
        assertEquals(64,rec.get("recommendedQuantity").asInt());
        assertEquals(rec,read(auth,"/recommendations/"+rec.get("id").asText(),200));
        var page=read(auth,"/recommendations?onlyPurchasable=false&size=1&page=1",200);
        assertEquals(2,page.get("totalElements").asInt());
        assertEquals("NO_SALES",page.at("/items/0/status").asText());
        String foreign=auth();
        read(foreign,"/recommendations/"+rec.get("id").asText(),404);
        read(foreign,"/analytics/recalculations/"+accepted.get("id").asText(),404);
        String snap=rec.get("snapshotId").asText();
        read(foreign,"/recommendations?snapshotId="+snap,404);
        response(put(path+"/inventory").header("Authorization",auth),Map.of("version",2,"quantity",500),200);
        assertTrue(read(auth,"/dashboard",200).at("/snapshot/isStale").asBoolean());
        worker.poll();
        assertEquals(0,read(auth,"/dashboard",200).get("productsToPurchase").asInt());
        assertEquals(rec,read(auth,"/recommendations?snapshotId="+snap,200).at("/items/0"));
    }

    @Test void failurePreservesLastSnapshot() throws Exception {
        String auth=auth(),id=product(auth,"Overflow");
        worker.poll();
        String first=read(auth,"/dashboard",200).at("/snapshot/id").asText();
        response(put("/api/v1/products/"+id+"/sales/"+AnalyticsService.today().minusDays(1)).header("Authorization",auth),
                Map.of("version",0,"quantity",Integer.MAX_VALUE),200);
        var job=start(auth,UUID.randomUUID().toString());
        worker.poll();
        assertEquals("NUMERIC_OVERFLOW",read(auth,"/analytics/recalculations/"+job.get("id").asText(),200).at("/error/code").asText());
        assertEquals(first,read(auth,"/dashboard",200).at("/snapshot/id").asText());
    }
}
