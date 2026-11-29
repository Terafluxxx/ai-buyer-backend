package ru.aibuyer.mvp.analytics;

import java.net.URI;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.aibuyer.mvp.catalog.CatalogService;

@RestController
@RequestMapping("/api/v1")
class AnalyticsController {
    private final AnalyticsService service;
    AnalyticsController(AnalyticsService service) { this.service=service; }

    private long company(Jwt jwt) { return CatalogService.id(jwt.getClaimAsString("companyId")); }
    private Map<String,String> query(HttpServletRequest request,String... allowed) {
        var keys=Set.of(allowed);
        var values=new HashMap<String,String>();
        request.getParameterMap().forEach((key,value)->{
            if (!keys.contains(key) || value.length!=1 || value[0].isEmpty()) throw AnalyticsService.bad();
            values.put(key,value[0]);
        });
        return values;
    }

    @GetMapping("/analytics/policy")
    Object policy(HttpServletRequest request) { query(request); return AnalyticsService.POLICY; }

    @PostMapping("/analytics/recalculations")
    Object start(@AuthenticationPrincipal Jwt jwt,@RequestHeader("Idempotency-Key") String key,
                 HttpServletRequest request) throws java.io.IOException {
        query(request);
        if (request.getInputStream().read()!=-1 || Collections.list(request.getHeaders("Idempotency-Key")).size()!=1)
            throw AnalyticsService.bad();
        UUID uuid;
        try { uuid=UUID.fromString(key); } catch(IllegalArgumentException ex) { throw AnalyticsService.bad(); }
        if (!uuid.toString().equalsIgnoreCase(key)) throw AnalyticsService.bad();
        var result=service.request(company(jwt),CatalogService.id(jwt.getSubject()),uuid);
        return ResponseEntity.accepted().location(URI.create("/api/v1/analytics/recalculations/"+result.id())).body(result);
    }

    @GetMapping("/analytics/recalculations/{id}")
    Object job(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
        query(request);return service.job(company(jwt),CatalogService.id(id));
    }

    @GetMapping("/recommendations")
    Object recommendations(@AuthenticationPrincipal Jwt jwt,HttpServletRequest request) {
        return service.recommendations(company(jwt),query(request,"snapshotId","status","productId","onlyPurchasable","size","page"));
    }

    @GetMapping("/recommendations/{id}")
    Object detail(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
        query(request);return service.detail(company(jwt),CatalogService.id(id));
    }

    @GetMapping("/dashboard")
    Object dashboard(@AuthenticationPrincipal Jwt jwt,HttpServletRequest request) {
        query(request);return service.dashboard(company(jwt));
    }
}
