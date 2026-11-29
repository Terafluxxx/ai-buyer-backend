package ru.aibuyer.mvp.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.aibuyer.mvp.catalog.CatalogService;
import ru.aibuyer.mvp.catalog.SupplierService;

@Component
class ImportRows {
    enum Outcome { CREATED, UPDATED, UNCHANGED }
    static class Invalid extends RuntimeException {
        final String field;
        Invalid(String field, String code) { super(code); this.field = field; }
    }
    private final CatalogService catalog;
    private final SupplierService suppliers;
    private final ObjectMapper json;
    private final JdbcTemplate db;

    ImportRows(CatalogService catalog, SupplierService suppliers, ObjectMapper json, JdbcTemplate db) {
        this.catalog = catalog;
        this.suppliers = suppliers;
        this.json = json;
        this.db = db;
    }

    static Map<String,String> fields(CsvFile file, CsvFile.Row row) {
        var fields = new LinkedHashMap<String,String>();
        for (int i = 0; i < file.header().size(); i++) fields.put(file.header().get(i),row.values().get(i).trim());
        return fields;
    }

    static List<String> key(CsvFile.Type type, Map<String,String> fields) {
        String sku = fields.get("sku");
        return switch (type) {
            case PRODUCTS, INVENTORY -> List.of(sku);
            case SALES -> List.of(sku,fields.get("sale_date"));
            case SUPPLIERS -> List.of(fields.get("supplier_name").toLowerCase(Locale.ROOT),sku);
        };
    }

    private static int integer(String field, String value, int min, int max) {
        try {
            if (!value.matches("[0-9]+")) throw new NumberFormatException();
            int n = Integer.parseInt(value);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {}
        throw new Invalid(field,"INVALID_VALUE");
    }

    private static void validate(String field,String value) {
        if (value.indexOf(0)>=0 || value.isEmpty() && !field.equals("category")) throw new Invalid(field,"INVALID_VALUE");
        switch (field) {
            case "quantity" -> integer(field,value,0,Integer.MAX_VALUE);
            case "min_order" -> integer(field,value,1,Integer.MAX_VALUE);
            case "delivery_days" -> integer(field,value,0,365);
            case "price" -> {
                if (!value.matches("(0|[1-9][0-9]{0,11})\\.[0-9]{2}")) throw new Invalid(field,"INVALID_VALUE");
            }
            case "sale_date" -> {
                try {
                    if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || LocalDate.parse(value).isAfter(LocalDate.now(ZoneOffset.UTC))) throw new Invalid(field,"INVALID_DATE");
                } catch (java.time.DateTimeException e) { throw new Invalid(field,"INVALID_DATE"); }
            }
            case "name","sku","category","supplier_name" -> {
                int size = field.equals("supplier_name") ? value.codePointCount(0,value.length()) : value.length();
                if (size > (field.equals("sku") ? 100 : 255)) throw new Invalid(field,"INVALID_VALUE");
            }
        }
    }

    private static Outcome change(int before, Object result) {
        if (before==0) return Outcome.CREATED;
        var record = (Map<?,?>) result;
        return Objects.equals(before,record.get("version")) ? Outcome.UNCHANGED : Outcome.UPDATED;
    }

    Outcome apply(long company, CsvFile.Type type, Map<String,String> fields) {
        db.queryForObject("SELECT id FROM company WHERE id=? FOR UPDATE",Long.class,company);
        Long product = null;
        for (var entry : fields.entrySet()) {
            validate(entry.getKey(),entry.getValue());
            if (entry.getKey().equals("sku")) {
                product = db.queryForList("SELECT id FROM product WHERE company_id=? AND sku=?",Long.class,company,entry.getValue()).stream().findFirst().orElse(null);
                if (product==null && type!=CsvFile.Type.PRODUCTS) throw new Invalid("sku","UNKNOWN_SKU");
            }
        }
        ObjectNode body = json.createObjectNode();
        switch (type) {
            case PRODUCTS -> {
                body.put("name",fields.get("name"));
                String category = fields.get("category");
                if (category==null || category.isEmpty()) body.putNull("category"); else body.put("category",category);
                if (product==null) {
                    catalog.create(company,body.put("sku",fields.get("sku")));
                    return Outcome.CREATED;
                }
                int version = (int)catalog.product(company,product).get("version");
                return change(version,catalog.patch(company,product,body.put("version",version)));
            }
            case INVENTORY -> {
                int version = (int)catalog.inventory(company,product).get("version");
                body.put("quantity",Integer.parseInt(fields.get("quantity"))).put("version",version);
                return change(version,catalog.setInventory(company,product,body));
            }
            case SALES -> {
                String day = fields.get("sale_date");
                int version = db.queryForList("SELECT version FROM sale WHERE company_id=? AND product_id=? AND sale_date=?",Integer.class,company,product,LocalDate.parse(day)).stream().findFirst().orElse(0);
                body.put("quantity",Integer.parseInt(fields.get("quantity"))).put("version",version);
                return change(version,catalog.setSale(company,product,day,body));
            }
            case SUPPLIERS -> {
                String name = fields.get("supplier_name");
                long supplier = db.queryForList("SELECT id FROM supplier WHERE company_id=? AND normalized_name=?",Long.class,company,name.toLowerCase(Locale.ROOT))
                        .stream().findFirst().orElseGet(()->Long.valueOf((String)suppliers.save(company,null,json.createObjectNode().put("name",name)).get("id")));
                int version = db.queryForList("SELECT version FROM supplier_product WHERE company_id=? AND product_id=? AND supplier_id=?",Integer.class,company,product,supplier).stream().findFirst().orElse(0);
                body.put("price",fields.get("price")).put("minOrder",Integer.parseInt(fields.get("min_order")))
                        .put("deliveryDays",Integer.parseInt(fields.get("delivery_days"))).put("version",version);
                return change(version,suppliers.putOffer(company,supplier,product,body));
            }
            default -> throw new IllegalStateException();
        }
    }
}
