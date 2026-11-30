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

    private JsonNode purchase(String auth,String key,Object body,int status) throws Exception {
        return response(post("/api/v1/purchases").header("Authorization",auth).header("Idempotency-Key",key),body,status);
    }
    private JsonNode transition(String auth,String id,int version,String state,int code) throws Exception {
        return response(patch("/api/v1/purchases/"+id+"/status").header("Authorization",auth),Map.of("version",version,"status",state),code);
    }
    private String supplier(String auth) throws Exception {
        return response(post("/api/v1/suppliers").header("Authorization",auth),Map.of("name","Wholesale"),201).get("id").asText();
    }
    private void offer(String auth,String supplier,String product,String price,int version) throws Exception {
        response(put("/api/v1/suppliers/"+supplier+"/products/"+product).header("Authorization",auth),
                Map.of("version",version,"price",price,"deliveryDays",7,"minOrder",2),200);
    }
    @Test void purchaseSnapshotIncomingAndReceipt() throws Exception {
        String auth=auth(),supplier=supplier(auth),p=product(auth,"Tea"), path="/api/v1/products/"+p;
        offer(auth,supplier,p,"10.00",0);
        response(patch(path).header("Authorization",auth),Map.of("version",1,"preferredSupplierId",supplier),200);
        response(put(path+"/sales/"+AnalyticsService.today().minusDays(1)).header("Authorization",auth),
                Map.of("version",0,"quantity",30),200);
        worker.poll();
        var rec=read(auth,"/recommendations",200).at("/items/0/id").asText();
        var line=Map.of("productId",p,"quantity",10,"recommendationId",rec);
        var body=Map.of("supplierId",supplier,"items",List.of(line));
        String key=UUID.randomUUID().toString();
        var draft=purchase(auth,key,body,201);
        String id=draft.get("id").asText();
        assertEquals("100.00",draft.get("totalCost").asText());
        read(auth(),"/purchases/"+id,404);
        assertEquals("DUPLICATE_PRODUCT",purchase(auth,UUID.randomUUID().toString(),Map.of("supplierId",supplier,"items",List.of(line,line)),422).get("code").asText());
        offer(auth,supplier,p,"20.00",1);
        assertEquals("STALE_RECOMMENDATION",purchase(auth,UUID.randomUUID().toString(),body,409).get("code").asText());
        transition(auth,id,1,"CREATED",200);
        transition(auth,id,2,"ORDERED",200);
        assertEquals(draft,purchase(auth,key,body,201));
        worker.poll();
        var item=read(auth,"/recommendations",200).at("/items/0");
        assertEquals(10,item.get("incomingQuantity").asInt());
        assertEquals(27,item.get("recommendedQuantity").asInt());
        var start=new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<Integer> receive=()->{
            start.await(10,java.util.concurrent.TimeUnit.SECONDS);
            return http.perform(patch("/api/v1/purchases/"+id+"/status").header("Authorization",auth)
                    .contentType("application/json").content(json.writeValueAsBytes(Map.of("version",3,"status","RECEIVED"))))
                    .andReturn().getResponse().getStatus();
        };
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=pool.submit(receive);
            var second=pool.submit(receive);
            var statuses=java.util.stream.Stream.of(first.get(15,java.util.concurrent.TimeUnit.SECONDS),
                    second.get(15,java.util.concurrent.TimeUnit.SECONDS)).sorted().toList();
            assertEquals(List.of(200,409),statuses);
        }
        assertEquals("100.00",read(auth,"/purchases/"+id,200).get("totalCost").asText());
        transition(auth,id,3,"RECEIVED",409);
        transition(auth,id,4,"RECEIVED",200);
        assertEquals(10,read(auth,"/products/"+p+"/inventory",200).get("quantity").asInt());
        worker.poll();
        assertEquals(0,read(auth,"/recommendations",200).at("/items/0/incomingQuantity").asInt());
        assertEquals(id,read(auth,"/purchases?status=RECEIVED",200).at("/items/0/id").asText());
    }

    @Test void receiptRollsBackEveryItemOnOverflow() throws Exception {
        String auth=auth(),s=supplier(auth),a=product(auth,"A"),b=product(auth,"B");
        offer(auth,s,a,"1.00",0);offer(auth,s,b,"2.00",0);
        var items=List.of(Map.of("productId",a,"quantity",2),Map.of("productId",b,"quantity",3));
        var draft=purchase(auth,UUID.randomUUID().toString(),Map.of("supplierId",s,"items",List.of(items.get(0))),201);
        String id=draft.get("id").asText();
        var replace=Map.of("supplierId",s,"items",items,"version",1);
        response(put("/api/v1/purchases/"+id).header("Authorization",auth),replace,200);
        assertEquals("8.00",transition(auth,id,2,"CREATED",200).get("totalCost").asText());
        transition(auth,id,3,"ORDERED",200);
        response(put("/api/v1/products/"+b+"/inventory").header("Authorization",auth),Map.of("quantity",Integer.MAX_VALUE,"version",1),200);
        assertEquals("NUMERIC_OVERFLOW",transition(auth,id,4,"RECEIVED",422).get("code").asText());
        assertEquals(0,read(auth,"/products/"+a+"/inventory",200).get("quantity").asInt());
        assertEquals("ORDERED",read(auth,"/purchases/"+id,200).get("status").asText());
        transition(auth,id,4,"CANCELLED",200);
    }
}
