package ru.aibuyer.mvp.catalog;
import java.net.URI;
import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1")
public class CatalogController {
 private final CatalogService service;
 private final SupplierService suppliers;
 private final PurchaseService purchases;
 private final PurchaseWebhook webhook;
 public CatalogController(CatalogService service,SupplierService suppliers,PurchaseService purchases,PurchaseWebhook webhook){
     this.webhook=webhook;
     this.service=service;this.suppliers=suppliers;this.purchases=purchases;
 }
 private long company(Jwt jwt){return CatalogService.id(jwt.getClaimAsString("companyId"));}
 private Map<String,String> query(HttpServletRequest r,String... allowed){var names=Set.of(allowed);var out=new HashMap<String,String>();r.getParameterMap().forEach((k,v)->{if(!names.contains(k)||v.length!=1||v[0].isEmpty())throw CatalogService.error(400,"BAD_REQUEST");out.put(k,v[0]);});return out;}
 @GetMapping("/products") public Object products(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r){return service.products(company(jwt),query(r,"page","size","q","sort","category"));}
 @PostMapping("/products") public Object create(@AuthenticationPrincipal Jwt jwt,@RequestBody JsonNode b,HttpServletRequest r){query(r);var p=service.create(company(jwt),b);return ResponseEntity.created(URI.create("/api/v1/products/"+p.get("id"))).body(p);}
 @GetMapping("/products/{id}") public Object product(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest r){query(r);return service.product(company(jwt),CatalogService.id(id));}
 @PatchMapping("/products/{id}") public Object patch(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode b,HttpServletRequest r){query(r);return service.patch(company(jwt),CatalogService.id(id),b);}
 @DeleteMapping("/products/{id}") public Object delete(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest r){var q=query(r,"version");if(!q.containsKey("version"))throw CatalogService.error(400,"BAD_REQUEST");service.delete(company(jwt),CatalogService.id(id),CatalogService.number(q.get("version"),0));return ResponseEntity.noContent().build();}
 @GetMapping("/inventory") public Object inventoryList(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r){return service.inventories(company(jwt),query(r,"page","size","productId"));}
 @GetMapping("/products/{id}/inventory") public Object inventory(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest r){query(r);return service.inventory(company(jwt),CatalogService.id(id));}
 @PutMapping("/products/{id}/inventory") public Object inventorySet(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode b,HttpServletRequest r){query(r);return service.setInventory(company(jwt),CatalogService.id(id),b);}
 @PutMapping("/products/{id}/sales/{day}") public Object sale(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@PathVariable String day,@RequestBody JsonNode b,HttpServletRequest r){query(r);return service.setSale(company(jwt),CatalogService.id(id),day,b);}
 @GetMapping("/sales") public Object sales(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r){return service.sales(company(jwt),query(r,"page","size","productId","dateFrom","dateTo"),false);}
 @GetMapping("/sales/summary") public Object summary(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r){return service.sales(company(jwt),query(r,"productId","dateFrom","dateTo"),true);}

 @GetMapping("/suppliers")
 public Object suppliers(@AuthenticationPrincipal Jwt jwt,HttpServletRequest request) {
     return suppliers.list(company(jwt),query(request,"page","size","sort","q"));
 }

 @PostMapping("/suppliers")
 public Object createSupplier(@AuthenticationPrincipal Jwt jwt,@RequestBody JsonNode body,HttpServletRequest request) {
     query(request);
     var supplier = suppliers.save(company(jwt),null,body);
     return ResponseEntity.created(URI.create("/api/v1/suppliers/"+supplier.get("id"))).body(supplier);
 }

 @GetMapping("/suppliers/{id}")
 public Object supplier(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
     query(request);
     return suppliers.supplier(company(jwt),CatalogService.id(id));
 }

 @PatchMapping("/suppliers/{id}")
 public Object renameSupplier(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode body,HttpServletRequest request) {
     query(request);
     return suppliers.save(company(jwt),CatalogService.id(id),body);
 }

 private int deleteVersion(HttpServletRequest request) {
     String value = query(request,"version").get("version");
     if(value==null) throw CatalogService.error(400,"BAD_REQUEST");
     return CatalogService.number(value,0);
 }

 @DeleteMapping("/suppliers/{id}")
 public ResponseEntity<Void> deleteSupplier(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
     suppliers.deleteSupplier(company(jwt),CatalogService.id(id),deleteVersion(request));
     return ResponseEntity.noContent().build();
 }

 @GetMapping("/products/{id}/suppliers")
 public Object offersForProduct(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
     return suppliers.offers(company(jwt),CatalogService.id(id),false,query(request,"page","size"));
 }

 @GetMapping("/suppliers/{id}/products")
 public Object offersFromSupplier(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
     return suppliers.offers(company(jwt),CatalogService.id(id),true,query(request,"page","size"));
 }

 @PutMapping("/suppliers/{supplier}/products/{product}")
 public Object putOffer(@AuthenticationPrincipal Jwt jwt,@PathVariable String supplier,@PathVariable String product,
                        @RequestBody JsonNode body,HttpServletRequest request) {
     query(request);
     return suppliers.putOffer(company(jwt),CatalogService.id(supplier),CatalogService.id(product),body);
 }

 @DeleteMapping("/suppliers/{supplier}/products/{product}")
 public ResponseEntity<Void> deleteOffer(@AuthenticationPrincipal Jwt jwt,@PathVariable String supplier,@PathVariable String product,
                                         HttpServletRequest request) {
     suppliers.deleteOffer(company(jwt),CatalogService.id(supplier),CatalogService.id(product),deleteVersion(request));
     return ResponseEntity.noContent().build();
 }

 private long user(Jwt jwt) { return CatalogService.id(jwt.getSubject()); }

 @GetMapping("/purchase-routes/current")
 public Object route(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r) {
     query(r);return purchases.route(company(jwt),user(jwt));
 }
 @PatchMapping("/purchases/{id}/approval")
 public Object decide(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode body,HttpServletRequest r) {
     query(r);return purchases.decide(company(jwt),user(jwt),CatalogService.id(id),body);
 }
 @GetMapping("/notifications")
 public Object inbox(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r) {
     query(r);return webhook.inbox(company(jwt),user(jwt));
 }
 @PatchMapping("/notifications/{id}")
 public Object markRead(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode body,HttpServletRequest r) {
     query(r);return webhook.markRead(company(jwt),user(jwt),CatalogService.id(id),body);
 }

 @GetMapping("/purchases")
 public Object purchases(@AuthenticationPrincipal Jwt jwt,HttpServletRequest r) {
     return purchases.list(company(jwt),query(r,"page","size","sort","status","supplierId","dateFrom","dateTo"));
 }
 @GetMapping("/purchases/{id}")
 public Object purchase(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest r) {
     query(r);return purchases.get(company(jwt),CatalogService.id(id));
 }
 @PostMapping("/purchases")
 public Object createPurchase(@AuthenticationPrincipal Jwt jwt,@RequestHeader("Idempotency-Key") String key,
                              @RequestBody JsonNode body,HttpServletRequest r) {
     query(r);
     UUID uuid;
     try { uuid=UUID.fromString(key); } catch(IllegalArgumentException e) { throw CatalogService.error(400,"BAD_REQUEST"); }
     if(!uuid.toString().equalsIgnoreCase(key) || Collections.list(r.getHeaders("Idempotency-Key")).size()!=1)
         throw CatalogService.error(400,"BAD_REQUEST");
     var purchase=purchases.create(company(jwt),CatalogService.id(jwt.getSubject()),uuid,body);
     return ResponseEntity.created(URI.create("/api/v1/purchases/"+purchase.get("id").asText())).body(purchase);
 }
 @PutMapping("/purchases/{id}")
 public Object replacePurchase(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode body,HttpServletRequest r) {
     query(r);return purchases.replace(company(jwt),user(jwt),CatalogService.id(id),body);
 }
 @PatchMapping("/purchases/{id}/status")
 public Object purchaseStatus(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@RequestBody JsonNode body,HttpServletRequest r) {
     query(r);return purchases.transition(company(jwt),user(jwt),CatalogService.id(id),body);
 }
}
