package ru.aibuyer.mvp.catalog;

import java.time.*;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name="demo.purchases",havingValue="true")
class PurchaseDemo implements ApplicationRunner {
    private final CatalogService catalog;
    private final SupplierService suppliers;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final String password;

    PurchaseDemo(CatalogService catalog,SupplierService suppliers,JdbcTemplate db,ObjectMapper json,
                 @Value("${demo.password}") String password) {
        this.catalog=catalog;this.suppliers=suppliers;this.db=db;this.json=json;this.password=password;
    }

    private long employee(long company,String name,String email) {
        return catalog.insert("INSERT INTO app_user(company_id,name,email,password_hash) VALUES(?,?,?,?)",
            company,name,email,new BCryptPasswordEncoder(12).encode(password));
    }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        if (db.queryForObject("SELECT COUNT(*) FROM purchase_route r JOIN app_user u ON r.buyer_id=u.id WHERE u.email=?",
                Integer.class,"buyer@module7.test") > 0) return;
        if (password.length()<8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Use 8 to 72 ASCII characters for DEMO_PASSWORD");
        long company=catalog.insert("INSERT INTO company(name) VALUES (?)","Север • Снабжение");
        long buyer=employee(company,"Анна Волкова","buyer@module7.test");
        long manager=employee(company,"Илья Орлов","manager@module7.test");
        db.update("INSERT INTO purchase_route(company_id,buyer_id,manager_id) VALUES(?,?,?)",company,buyer,manager);
        String supplier=(String)suppliers.save(company,null,json.valueToTree(Map.of("name","Таёжный кофе"))).get("id");
        String product=(String)catalog.create(company,json.valueToTree(Map.of("sku","CF-01","name","Кофе в зёрнах, 1 кг"))).get("id");
        long id=Long.parseLong(product);
        suppliers.putOffer(company,Long.parseLong(supplier),id,json.valueToTree(Map.of(
            "price","1250.00","minOrder",2,"deliveryDays",5,"version",0)));
        catalog.patch(company,id,json.valueToTree(Map.of("version",1,"preferredSupplierId",supplier)));
        catalog.setSale(company,id,LocalDate.now(ZoneOffset.UTC).minusDays(1).toString(),
            json.valueToTree(Map.of("version",0,"quantity",60)));
    }
}
