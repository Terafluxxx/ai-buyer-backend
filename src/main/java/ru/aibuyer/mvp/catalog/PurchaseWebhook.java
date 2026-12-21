package ru.aibuyer.mvp.catalog;

import java.time.Duration;
import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import static ru.aibuyer.mvp.catalog.CatalogService.*;

@RestController
class PurchaseWebhook {
    private final JdbcTemplate db;
    private final CatalogService catalog;
    private final String key = UUID.randomUUID().toString();
    private final RestClient client;
    private static final String FIELDS = "SELECT id,purchase_id,message,created_at,read_at FROM purchase_event ";
    private static final String VISIBLE = "WHERE company_id=? AND recipient_id=? AND delivered_at IS NOT NULL ";

    PurchaseWebhook(JdbcTemplate db, CatalogService catalog, @Value("${server.port:8080}") int port) {
        this.db = db;
        this.catalog = catalog;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(2));
        client = RestClient.builder().requestFactory(factory).baseUrl("http://127.0.0.1:"+port).build();
    }

    // A separate HTTP request sees committed events only. Retry on the next poll.
    @Scheduled(fixedDelay=1500, initialDelay=3000)
    public void deliver() {
        var ids = db.queryForList("SELECT id FROM purchase_event WHERE delivered_at IS NULL ORDER BY id LIMIT 50",Long.class);
        for (long id : ids) {
            try {
                client.post().uri("/internal/webhooks/purchases").header("X-Event-Key",key)
                    .body(Map.of("eventId",id)).retrieve().toBodilessEntity();
            } catch (RestClientException e) {
                LoggerFactory.getLogger(getClass()).warn("Delivery pending for purchase event {}",id);
                break;
            }
        }
    }

    record Event(long eventId) {}

    @PostMapping("/internal/webhooks/purchases")
    ResponseEntity<Void> receive(@RequestHeader(value="X-Event-Key",required=false) String supplied,
                                 @RequestBody Event event) {
        if (!key.equals(supplied)) return ResponseEntity.status(403).build();
        db.update("UPDATE purchase_event SET delivered_at=CURRENT_TIMESTAMP WHERE id=? AND delivered_at IS NULL",event.eventId());
        return ResponseEntity.noContent().build();
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Object inbox(long company,long user) {
        var items = catalog.rows(FIELDS+VISIBLE+"ORDER BY CASE WHEN read_at IS NULL THEN 0 ELSE 1 END,id DESC LIMIT 50",company,user);
        var unread = db.queryForObject("SELECT COUNT(*) FROM purchase_event "+VISIBLE+"AND read_at IS NULL",Long.class,company,user);
        return Map.of("items",items,"unread",unread);
    }

    @Transactional
    public Object markRead(long company,long user,long id,JsonNode body) {
        fields(body,"read");
        if (!body.path("read").isBoolean() || !body.path("read").booleanValue()) throw error(422,"VALIDATION_ERROR");
        db.update("UPDATE purchase_event SET read_at=CURRENT_TIMESTAMP "+VISIBLE+"AND id=? AND read_at IS NULL",company,user,id);
        return catalog.rows(FIELDS+VISIBLE+"AND id=?",company,user,id).stream().findFirst()
            .orElseThrow(()->error(404,"RESOURCE_NOT_FOUND"));
    }
}
