package ru.aibuyer.mvp.imports;

import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:imports;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USER:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}",
        "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.auth.attempt-limit=1000","app.import.initial-delay-ms=3600000"})
@AutoConfigureMockMvc
class ImportIntegrationTest {
    @Autowired MockMvc http;
    @Autowired ImportWorker worker;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    private String register() throws Exception {
        var data=Map.of("name","Buyer","email",UUID.randomUUID()+"@example.com","password","Password123","companyName","Shop");
        var response=http.perform(post("/api/v1/auth/register").contentType("application/json").content(json.writeValueAsBytes(data)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return "Bearer "+json.readTree(response.getContentAsByteArray()).get("accessToken").asText();
    }

    private org.springframework.test.web.servlet.ResultActions upload(String auth,String key,String type,String csv) throws Exception {
        return http.perform(multipart("/api/v1/imports").file(new MockMultipartFile("file","data.csv","text/csv",
                csv.getBytes(StandardCharsets.UTF_8))).param("type",type).header("Authorization",auth).header("Idempotency-Key",key));
    }

    private JsonNode job(String auth,String id) throws Exception {
        var response=http.perform(get("/api/v1/imports/"+id).header("Authorization",auth)).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private String submit(String auth,String key,String type,String csv) throws Exception {
        var response=upload(auth,key,type,csv).andExpect(status().isAccepted()).andExpect(jsonPath("status").value("QUEUED")).andReturn().getResponse();
        String id=json.readTree(response.getContentAsByteArray()).get("id").asText();
        assertEquals("/api/v1/imports/"+id,response.getHeader("Location"));
        return id;
    }

    private JsonNode finish(String auth,String type,String csv) throws Exception {
        String id=submit(auth,UUID.randomUUID().toString(),type,csv);
        worker.poll();
        return job(auth,id);
    }

    @Test void fourTypesAndIdempotentReplay() throws Exception {
        String auth=register(), other=register(), key=UUID.randomUUID().toString();
        String products="sku,name\nTEA,Чай", id=submit(auth,key,"PRODUCTS",products);
        worker.poll();
        assertEquals(1,job(auth,id).get("createdCount").asInt());
        assertEquals(id,submit(auth,key,"PRODUCTS",products));
        upload(auth,key,"PRODUCTS",products+"1").andExpect(status().isConflict());
        http.perform(get("/api/v1/imports/"+id).header("Authorization",other)).andExpect(status().isNotFound());
        assertEquals(1,finish(auth,"PRODUCTS",products).get("unchangedCount").asInt());
        assertEquals(1,finish(auth,"INVENTORY","sku,quantity\nTEA,8").get("updatedCount").asInt());
        assertEquals(1,finish(auth,"SALES","sku,quantity,sale_date\nTEA,3,2020-01-01").get("createdCount").asInt());
        var suppliers=finish(auth,"SUPPLIERS","sku,supplier_name,price,min_order,delivery_days\nTEA,Store,4.00,2,7");
        assertEquals(1,suppliers.get("createdCount").asInt(),suppliers.toString());
        http.perform(get("/api/v1/inventory").header("Authorization",auth)).andExpect(jsonPath("items[0].quantity").value(8));
        assertEquals("COMPLETED",suppliers.get("status").asText());
    }

    @Test void invalidFileAndPartialRows() throws Exception {
        String auth=register();
        var failed=finish(auth,"PRODUCTS","sku,name\nTEA,Tea\nBROKEN");
        assertEquals("INVALID_CSV",failed.at("/error/code").asText());
        assertEquals(0,failed.get("processedRows").asInt());
        var result=finish(auth,"PRODUCTS","sku,name\nTEA,\nTEA,Tea\nCOFFEE,Coffee");
        assertEquals("COMPLETED_WITH_ERRORS",result.get("status").asText());
        assertEquals(3,result.get("processedRows").asInt());
        http.perform(get("/api/v1/imports/"+result.get("id").asText()+"/errors").header("Authorization",auth))
                .andExpect(jsonPath("items[0].field").value("name")).andExpect(jsonPath("items[1].row").value(3))
                .andExpect(jsonPath("items[1].code").value("DUPLICATE_ROW"));
    }

    @Test void resumesAtCommittedCursorAndReservesEarlierKeys() throws Exception {
        String auth=register();
        String id=submit(auth,UUID.randomUUID().toString(),"PRODUCTS","sku,name\nA,Old\nA,Duplicate\nB,New");
        db.update("UPDATE import_job SET status='RUNNING',total_rows=3,processed_rows=1,unchanged_count=1 WHERE id=?",Long.valueOf(id));
        worker.poll();
        var result=job(auth,id);
        assertEquals("COMPLETED_WITH_ERRORS",result.get("status").asText());
        assertEquals(1,result.get("unchangedCount").asInt());
        assertEquals(1,result.get("createdCount").asInt());
        assertEquals(1,result.get("errorCount").asInt());
    }
}
