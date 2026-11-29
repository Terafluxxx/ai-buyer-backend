package ru.aibuyer.mvp.catalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:catalog;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}","spring.datasource.username=${TEST_DATABASE_USER:sa}","spring.datasource.password=${TEST_DATABASE_PASSWORD:}","app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.auth.attempt-limit=1000"})
@AutoConfigureMockMvc
class CatalogIntegrationTest {
 @Autowired MockMvc http;@Autowired ObjectMapper json;
 String token()throws Exception {String email=java.util.UUID.randomUUID()+"@example.com";return json.readTree(http.perform(post("/api/v1/auth/register").contentType("application/json").content("{\"name\":\"B\",\"email\":\""+email+"\",\"password\":\"Password123\",\"companyName\":\"Store\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("accessToken").asText();}
 String product(String t)throws Exception{return json.readTree(http.perform(post("/api/v1/products").header("Authorization","Bearer "+t).contentType("application/json").content("{\"sku\":\"TEA\",\"name\":\"Tea\",\"category\":\"Drink\"}")).andExpect(status().isCreated()).andExpect(jsonPath("version").value(1)).andReturn().getResponse().getContentAsString()).get("id").asText();}
 @Test void inventorySalesAndDeletion()throws Exception{
  String t=token(),id=product(t),day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1).toString();String path="/api/v1/products/"+id;
  http.perform(get(path+"/inventory").header("Authorization","Bearer "+t)).andExpect(status().isOk()).andExpect(jsonPath("quantity").value(0));
  http.perform(put(path+"/inventory").header("Authorization","Bearer "+t).contentType("application/json").content("{\"quantity\":10,\"version\":1}")).andExpect(status().isOk()).andExpect(jsonPath("version").value(2));
  http.perform(put(path+"/inventory").header("Authorization","Bearer "+t).contentType("application/json").content("{\"quantity\":20,\"version\":1}")).andExpect(status().isConflict());
  http.perform(put(path+"/sales/"+day).header("Authorization","Bearer "+t).contentType("application/json").content("{\"quantity\":60,\"version\":0}")).andExpect(status().isOk()).andExpect(jsonPath("version").value(1));
  http.perform(put(path+"/sales/"+day).header("Authorization","Bearer "+t).contentType("application/json").content("{\"quantity\":60,\"version\":1}")).andExpect(status().isOk()).andExpect(jsonPath("version").value(1));
  http.perform(get(path+"/inventory").header("Authorization","Bearer "+t)).andExpect(jsonPath("quantity").value(10));
  http.perform(get("/api/v1/sales/summary?dateFrom="+day+"&dateTo="+day).header("Authorization","Bearer "+t)).andExpect(status().isOk()).andExpect(jsonPath("totalQuantity").value(60)).andExpect(jsonPath("productCount").value(1));
  http.perform(delete(path+"?version=1").header("Authorization","Bearer "+t)).andExpect(status().isConflict());
 }
 @Test void isolationAndValidation()throws Exception{
  String a=token(),b=token(),id=product(a);product(b);
  http.perform(get("/api/v1/products/"+id).header("Authorization","Bearer "+b)).andExpect(status().isNotFound());
  http.perform(get("/api/v1/inventory?productId="+id).header("Authorization","Bearer "+b)).andExpect(status().isNotFound());
  http.perform(put("/api/v1/products/"+id+"/inventory").header("Authorization","Bearer "+b).contentType("application/json").content("{\"quantity\":8,\"version\":1}")).andExpect(status().isNotFound());
  http.perform(put("/api/v1/products/"+id+"/inventory").header("Authorization","Bearer "+a).contentType("application/json").content("{\"quantity\":1.5,\"version\":1}")).andExpect(status().isUnprocessableEntity());
  http.perform(get("/api/v1/products?size=101").header("Authorization","Bearer "+a)).andExpect(status().isBadRequest());
  http.perform(get("/api/v1/products?unknown=x").header("Authorization","Bearer "+a)).andExpect(status().isBadRequest());
 }
 @Test void patchNoopPaginationAndUniqueSku()throws Exception{
  String t=token(),id=product(t),path="/api/v1/products/"+id;
  http.perform(patch(path).header("Authorization","Bearer "+t).contentType("application/json").content("{\"name\":\"Tea\",\"version\":1}")).andExpect(status().isOk()).andExpect(jsonPath("version").value(1));
  http.perform(patch(path).header("Authorization","Bearer "+t).contentType("application/json").content("{\"category\":null,\"version\":1}")).andExpect(status().isOk()).andExpect(jsonPath("version").value(2));
  http.perform(post("/api/v1/products").header("Authorization","Bearer "+t).contentType("application/json").content("{\"sku\":\"TEA\",\"name\":\"duplicate\"}")).andExpect(status().isConflict()).andExpect(jsonPath("code").value("SKU_ALREADY_EXISTS"));
  http.perform(get("/api/v1/products?q=tea&page=2&size=1").header("Authorization","Bearer "+t)).andExpect(status().isOk()).andExpect(jsonPath("items").isEmpty()).andExpect(jsonPath("totalElements").value(1));
  http.perform(delete(path+"?version=2").header("Authorization","Bearer "+t)).andExpect(status().isNoContent());
  http.perform(get(path).header("Authorization","Bearer "+t)).andExpect(status().isNotFound());
 }

 @Test void supplierOfferLifecycle() throws Exception {
     String owner = token(), other = token(), productId = product(owner);
     String auth = "Bearer " + owner, foreign = "Bearer " + other;
     String suppliers = "/api/v1/suppliers", product = "/api/v1/products/" + productId;
     String created = http.perform(post(suppliers).header("Authorization",auth).contentType("application/json")
             .content("{\"name\":\"Supplier\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
     String id = json.readTree(created).get("id").asText();
     String supplier = suppliers + "/" + id, offer = supplier + "/products/" + productId;
     String terms = "{\"price\":\"15.00\",\"deliveryDays\":3,\"minOrder\":8,\"version\":0}";
     http.perform(post(suppliers).header("Authorization",auth).contentType("application/json").content("{\"name\":\" supplier \"}"))
             .andExpect(status().isConflict()).andExpect(jsonPath("code").value("SUPPLIER_ALREADY_EXISTS"));
     http.perform(put(offer).header("Authorization",foreign).contentType("application/json").content(terms)).andExpect(status().isNotFound());
     http.perform(put(offer).header("Authorization",auth).contentType("application/json").content(terms))
             .andExpect(status().isOk()).andExpect(jsonPath("price").value("15.00")).andExpect(jsonPath("version").value(1));
     http.perform(put(offer).header("Authorization",auth).contentType("application/json").content(terms)).andExpect(status().isConflict());
     http.perform(get(product+"/suppliers").header("Authorization",auth)).andExpect(jsonPath("items[0].supplierId").value(id));
     http.perform(patch(product).header("Authorization",auth).contentType("application/json")
             .content(json.writeValueAsString(java.util.Map.of("version",1,"preferredSupplierId",id))))
             .andExpect(status().isOk()).andExpect(jsonPath("preferredSupplierId").value(id));
     http.perform(delete(offer+"?version=1").header("Authorization",auth)).andExpect(status().isConflict());
     http.perform(delete(supplier+"?version=1").header("Authorization",auth)).andExpect(status().isConflict());
     http.perform(patch(product).header("Authorization",auth).contentType("application/json")
             .content("{\"preferredSupplierId\":null,\"version\":2}")).andExpect(status().isOk());
     http.perform(delete(offer+"?version=1").header("Authorization",auth)).andExpect(status().isNoContent());
     http.perform(delete(supplier+"?version=1").header("Authorization",auth)).andExpect(status().isNoContent());
 }

 @Autowired org.springframework.jdbc.core.JdbcTemplate db;

 private void expectRevision(long company, int expected) {
     org.junit.jupiter.api.Assertions.assertEquals(expected, db.queryForObject(
             "SELECT data_revision FROM company WHERE id=?", Integer.class, company));
 }

 @Test void supplierDirectoryKeepsAnalyticsRevision() throws Exception {
     String auth = "Bearer " + token();
     String suppliers = "/api/v1/suppliers";
     var created = http.perform(post(suppliers).header("Authorization",auth).contentType("application/json")
             .content("{\"name\":\"First\"}")).andExpect(status().isCreated()).andReturn();
     var body = json.readTree(created.getResponse().getContentAsByteArray());
     String path = suppliers + "/" + body.get("id").asText();
     long company = body.get("companyId").asLong();
     expectRevision(company,0);
     http.perform(patch(path).header("Authorization",auth).contentType("application/json")
             .content("{\"name\":\"Second\",\"version\":1}")).andExpect(status().isOk())
             .andExpect(jsonPath("version").value(2));
     expectRevision(company,0);
     http.perform(delete(path+"?version=2").header("Authorization",auth)).andExpect(status().isNoContent());
     expectRevision(company,0);
 }

 @Test void supplierUnicodeBoundaries() throws Exception {
     String auth = "Bearer " + token(), path = "/api/v1/suppliers";
     for (String name : java.util.List.of("A"+(char)0+"B", "😀".repeat(256))) {
         http.perform(post(path).header("Authorization",auth).contentType("application/json")
                 .content(json.writeValueAsBytes(java.util.Map.of("name",name))))
                 .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("details[0].field").value("name"));
     }
     for (String name : java.util.List.of("😀".repeat(255),"İ".repeat(100))) {
         http.perform(post(path).header("Authorization",auth).contentType("application/json")
                 .content(json.writeValueAsBytes(java.util.Map.of("name",name))))
                 .andExpect(status().isCreated()).andExpect(jsonPath("name").value(name));
     }
     http.perform(get(path).param("q","İ".repeat(100)).header("Authorization",auth))
             .andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(1));
     http.perform(get(path).param("q","İ".repeat(101)).header("Authorization",auth)).andExpect(status().isBadRequest());
 }
}
