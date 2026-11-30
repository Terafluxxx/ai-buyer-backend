package ru.aibuyer.mvp.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static ru.aibuyer.mvp.catalog.CatalogService.*;

@Service
public class SupplierService {
    private static final String SUPPLIER = "SELECT id, company_id, name, version, created_at ";
    private static final String OFFER = "SELECT id, supplier_id, product_id, price, delivery_days, min_order, version, created_at ";
    private static final String PAIR = " FROM supplier_product WHERE company_id=? AND supplier_id=? AND product_id=?";
    private final JdbcTemplate db;
    private final CatalogService catalog;

    public SupplierService(JdbcTemplate db, CatalogService catalog) {
        this.db = db;
        this.catalog = catalog;
    }

    public Map<String,Object> supplier(long company, long id) {
        return catalog.rows(SUPPLIER + "FROM supplier WHERE company_id=? AND id=?", company, id)
                .stream().findFirst().orElseThrow(() -> error(404,"RESOURCE_NOT_FOUND"));
    }

    public Object list(long company, Map<String,String> query) {
        var args = new ArrayList<Object>(List.of(company));
        String where = "FROM supplier WHERE company_id=?";
        if (query.containsKey("q")) {
            String term = query.get("q").trim();
            if (!validText(query.get("q"), term, 100)) throw error(400,"BAD_REQUEST");
            where += " AND POSITION(? IN normalized_name)>0";
            args.add(term.toLowerCase(Locale.ROOT));
        }
        String order = switch (query.getOrDefault("sort","name,asc")) {
            case "name,asc" -> "name ASC,id ASC";
            case "name,desc" -> "name DESC,id ASC";
            default -> throw error(400,"BAD_REQUEST");
        };
        return catalog.page(SUPPLIER, where, order, args, query);
    }

    private static boolean validText(String raw, String trimmed, int limit) {
        return raw.indexOf(0) < 0 && !trimmed.isEmpty()
                && trimmed.codePointCount(0, trimmed.length()) <= limit
                && trimmed.codePoints().noneMatch(cp -> cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    @Transactional
    public Map<String,Object> save(long company, Long id, JsonNode body) {
        if (id==null) fields(body,"name");
        else fields(body,"name","version");
        String raw = body.path("name").textValue();
        String name = raw == null ? "" : raw.trim();
        if (raw == null || !validText(raw, name, 255)) {
            throw ru.aibuyer.mvp.auth.ApiException.invalidField("name", "Введите имя поставщика длиной от 1 до 255 символов без нулевого символа.");
        }
        String normalized = name.toLowerCase(Locale.ROOT);
        catalog.lock(company);
        try {
            if (id==null) {
                id = catalog.insert("INSERT INTO supplier(company_id,name,normalized_name) VALUES (?,?,?)", company,name,normalized);
            } else {
                var current = supplier(company,id);
                int v = integer(body,"version");
                version(current,v);
                if (name.equals(current.get("name"))) return current;
                db.update("UPDATE supplier SET name=?,normalized_name=?,version=? WHERE company_id=? AND id=?",name,normalized,next(v),company,id);
            }
        } catch (DuplicateKeyException ex) {
            throw error(409,"SUPPLIER_ALREADY_EXISTS");
        }
        return supplier(company,id);
    }

    @Transactional
    public void deleteSupplier(long company,long id,int v) {
        catalog.lock(company);
        version(supplier(company,id),v);
        if (db.queryForObject("SELECT COUNT(*) FROM purchase WHERE company_id=? AND supplier_id=?",Long.class,company,id)>0 ||
            db.queryForObject("SELECT COUNT(*) FROM supplier_product WHERE company_id=? AND supplier_id=?",Long.class,company,id)>0)
            throw error(409,"RESOURCE_IN_USE");
        db.update("DELETE FROM supplier WHERE company_id=? AND id=?",company,id);
    }

    public Object offers(long company,long id,boolean bySupplier,Map<String,String> query) {
        if (bySupplier) supplier(company,id);
        else catalog.product(company,id);
        return catalog.page(OFFER, bySupplier ? "FROM supplier_product WHERE company_id=? AND supplier_id=?"
                : "FROM supplier_product WHERE company_id=? AND product_id=?", bySupplier ? "product_id" : "supplier_id",
                List.of(company,id),query);
    }

    @Transactional
    public Object putOffer(long company,long supplier,long product,JsonNode body) {
        fields(body,"price","deliveryDays","minOrder","version");
        String amount = str(body,"price",15,false);
        int days = integer(body,"deliveryDays"), minimum = integer(body,"minOrder"), v = integer(body,"version");
        if (!amount.matches("(0|[1-9][0-9]{0,11})\\.[0-9]{2}") || days>365 || minimum<1)
            throw error(422,"VALIDATION_ERROR");
        catalog.lock(company);
        supplier(company,supplier);
        catalog.product(company,product);
        var current = catalog.rows(OFFER+PAIR,company,supplier,product);
        BigDecimal price = new BigDecimal(amount);
        if (current.isEmpty()) {
            if (v!=0) throw error(409,"VERSION_CONFLICT");
            db.update("INSERT INTO supplier_product(company_id,supplier_id,product_id,price,delivery_days,min_order) VALUES (?,?,?,?,?,?)",
                    company,supplier,product,price,days,minimum);
        } else {
            var row = current.get(0);
            version(row,v);
            if (amount.equals(row.get("price")) && Objects.equals(days,row.get("deliveryDays")) && Objects.equals(minimum,row.get("minOrder"))) return row;
            db.update("UPDATE supplier_product SET price=?,delivery_days=?,min_order=?,version=? WHERE company_id=? AND supplier_id=? AND product_id=?",
                    price,days,minimum,next(v),company,supplier,product);
        }
        catalog.revision(company);
        return catalog.rows(OFFER+PAIR,company,supplier,product).get(0);
    }

    @Transactional
    public void deleteOffer(long company,long supplier,long product,int v) {
        catalog.lock(company);
        var row = catalog.rows(OFFER+PAIR,company,supplier,product).stream().findFirst()
                .orElseThrow(() -> error(404,"RESOURCE_NOT_FOUND"));
        version(row,v);
        if (Long.toString(supplier).equals(catalog.product(company,product).get("preferredSupplierId"))) throw error(409,"RESOURCE_IN_USE");
        if (db.queryForObject("""
                SELECT COUNT(*) FROM purchase p JOIN purchase_item i ON i.purchase_id=p.id
                WHERE p.company_id=? AND p.supplier_id=? AND i.product_id=? AND p.status IN ('DRAFT','CREATED')
                """,Long.class,company,supplier,product)>0) throw error(409,"RESOURCE_IN_USE");
        db.update("DELETE"+PAIR,company,supplier,product);
        catalog.revision(company);
    }
}
