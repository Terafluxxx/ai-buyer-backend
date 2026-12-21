package ru.aibuyer.mvp.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static ru.aibuyer.mvp.catalog.CatalogService.*;

@Service
public class PurchaseService {
    enum Status { DRAFT, CREATED, ORDERED, RECEIVED, CANCELLED }
    record Item(long productId, int quantity, Long recommendationId) {}
    record Input(long supplierId, List<Item> items) {}
    record Quote(Item item, BigDecimal price, BigDecimal total, int days, int minimum) {}
    private static final BigDecimal LIMIT=new BigDecimal("999999999999.99");
    private static final String ITEMS="SELECT id,product_id,quantity,recommendation_id,price,line_total,delivery_days,min_order FROM purchase_item WHERE purchase_id=? ORDER BY id";
    private final CatalogService catalog;
    private final SupplierService suppliers;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final boolean postgres;

    public PurchaseService(CatalogService catalog,SupplierService suppliers,JdbcTemplate db,ObjectMapper json) {
        this.catalog=catalog;this.suppliers=suppliers;this.db=db;this.json=json;
        postgres=Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)
                c -> "PostgreSQL".equals(c.getMetaData().getDatabaseProductName())));
    }

    private Input input(JsonNode body,boolean replace) {
        if (replace) fields(body,"supplierId","items","version"); else fields(body,"supplierId","items");
        long supplier=id(str(body,"supplierId",19,false));
        JsonNode rows=body.path("items");
        if (!rows.isArray() || rows.size()<1 || rows.size()>100) throw error(422,"VALIDATION_ERROR");
        var items=new ArrayList<Item>();
        var products=new HashSet<Long>();
        for (var row:rows) {
            fields(row,"productId","quantity","recommendationId");
            long product=id(str(row,"productId",19,false));
            if (!products.add(product)) throw error(422,"DUPLICATE_PRODUCT");
            int quantity=integer(row,"quantity");
            if (quantity==0) throw error(422,"VALIDATION_ERROR");
            String rec=str(row,"recommendationId",19,true);
            items.add(new Item(product,quantity,rec==null?null:id(rec)));
        }
        return new Input(supplier,items);
    }

    private List<Quote> quote(long company,Input input) {
        suppliers.supplier(company,input.supplierId());
        var lines=new ArrayList<Quote>();
        for (Item item:input.items()) {
            catalog.product(company,item.productId());
            if (item.recommendationId()!=null) validateRecommendation(company,input.supplierId(),item);
            var offer=db.queryForList("SELECT price,delivery_days,min_order FROM supplier_product WHERE company_id=? AND supplier_id=? AND product_id=?",
                    company,input.supplierId(),item.productId()).stream().findFirst().orElseThrow(()->error(404,"RESOURCE_NOT_FOUND"));
            int minimum=(int)offer.get("min_order");
            if(item.quantity()<minimum) throw error(422,"MIN_ORDER_NOT_MET");
            var price=(BigDecimal)offer.get("price");
            var total=price.multiply(BigDecimal.valueOf(item.quantity()));
            lines.add(new Quote(item,price,total,(int)offer.get("delivery_days"),minimum));
        }
        return lines;
    }

    private void validateRecommendation(long company,long supplier,Item item) {
        var valid=db.query("""
            SELECT r.product_id,r.quantity,r.payload,s.id=(SELECT MAX(id) FROM analytics_snapshot WHERE company_id=c.id)
              AND s.data_revision=c.data_revision AND s.as_of_date=? AS fresh
            FROM recommendation r JOIN analytics_snapshot s ON s.id=r.snapshot_id JOIN company c ON c.id=s.company_id
            WHERE c.id=? AND r.id=?
            """,(r,i)->r.getBoolean("fresh") && r.getLong("product_id")==item.productId() && r.getInt("quantity")>0
                    && String.valueOf(supplier).equals(parse(r.getString("payload")).path("supplierId").asText()),
                LocalDate.now(ZoneOffset.UTC),company,item.recommendationId());
        if (valid.isEmpty()) throw error(404,"RESOURCE_NOT_FOUND");
        if (!valid.get(0)) throw error(409,"STALE_RECOMMENDATION");
    }
    private static BigDecimal total(List<Quote> quote) {
        BigDecimal total=quote.stream().map(Quote::total).reduce(BigDecimal.ZERO,BigDecimal::add);
        if (total.compareTo(LIMIT)>0) throw error(422,"NUMERIC_OVERFLOW");
        return total;
    }
    private void write(long company,long purchase,List<Quote> lines) {
        for(var q:lines) db.update("""
                INSERT INTO purchase_item(company_id,purchase_id,product_id,quantity,recommendation_id,price,line_total,delivery_days,min_order)
                VALUES(?,?,?,?,?,?,?,?,?)
                """,company,purchase,q.item().productId(),q.item().quantity(),q.item().recommendationId(),q.price(),q.total(),q.days(),q.minimum());
    }
    private JsonNode parse(String text) {
        try { return json.readTree(text); }
        catch(com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    @Transactional
    public JsonNode create(long company,long user,UUID key,JsonNode body) {
        PurchaseRoute.load(db,company).requireBuyer(user);
        Input input=input(body,false);
        String canonical=json.valueToTree(input).toString();
        if(postgres) {
            long lockKey=UUID.nameUUIDFromBytes((company+"/"+user+"/purchases/"+key)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).getMostSignificantBits();
            if(!Boolean.TRUE.equals(db.queryForObject("SELECT pg_try_advisory_xact_lock(?)",Boolean.class,lockKey)))
                throw error(409,"REQUEST_IN_PROGRESS");
        }
        catalog.lock(company);
        var saved=db.queryForList("SELECT body,response FROM purchase_request WHERE company_id=? AND user_id=? AND request_key=?",company,user,key);
        if(!saved.isEmpty()) {
            if(!canonical.equals(saved.get(0).get("body"))) throw error(409,"IDEMPOTENCY_KEY_REUSED");
            return parse((String)saved.get(0).get("response"));
        }
        var lines=quote(company,input);
        long purchase=catalog.insert("INSERT INTO purchase(company_id,created_by_user_id,supplier_id,total_cost) VALUES(?,?,?,?)",
                company,user,input.supplierId(),total(lines));
        write(company,purchase,lines);
        JsonNode response=json.valueToTree(get(company,purchase));
        db.update("INSERT INTO purchase_request(company_id,user_id,request_key,purchase_id,body,response) VALUES(?,?,?,?,?,?)",
                company,user,key,purchase,canonical,response.toString());
        return response;
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> get(long company,long purchase) {
        var row=catalog.rows("SELECT * FROM purchase WHERE company_id=? AND id=?",company,purchase)
                .stream().findFirst().orElseThrow(()->error(404,"RESOURCE_NOT_FOUND"));
        row.put("items",catalog.rows(ITEMS,purchase));
        return row;
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Object list(long company,Map<String,String> query) {
        String where="FROM purchase WHERE company_id=?";
        var args=new ArrayList<Object>(List.of(company));
        if(query.containsKey("supplierId")) {
            long supplier=id(query.get("supplierId")); suppliers.supplier(company,supplier);
            where+=" AND supplier_id=?";args.add(supplier);
        }
        if(query.containsKey("status")) {
            try { args.add(Status.valueOf(query.get("status")).name()); } catch(IllegalArgumentException ex) { throw error(400,"BAD_REQUEST"); }
            where+=" AND status=?";
        }
        LocalDate from=query.containsKey("dateFrom") ? date(query.get("dateFrom")) : null;
        LocalDate to=query.containsKey("dateTo") ? date(query.get("dateTo")) : null;
        if (from!=null && to!=null && from.isAfter(to)) throw error(400,"BAD_REQUEST");
        if (from!=null) { where+=" AND created_at>=?"; args.add(from.atStartOfDay().atOffset(ZoneOffset.UTC)); }
        if (to!=null) { where+=" AND created_at<?"; args.add(to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)); }
        String order=switch(query.getOrDefault("sort","createdAt,desc")) {
            case "createdAt,asc" -> "created_at ASC,id ASC";
            case "createdAt,desc" -> "created_at DESC,id ASC";
            default -> throw error(400,"BAD_REQUEST");
        };
        var page=catalog.page("SELECT *",where,order,args,query);
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)page.get("items");
        for(var row:rows) row.put("items",catalog.rows(ITEMS,id((String)row.get("id"))));
        var report=new LinkedHashMap<String,Object>(page);
        report.putAll(catalog.rows("""
            SELECT COALESCE(SUM(total_cost),0) AS total_cost,
                   COUNT(CASE WHEN approval='APPROVED' THEN 1 END) AS approved,
                   COUNT(CASE WHEN approval='REJECTED' THEN 1 END) AS rejected
            """+where,args.toArray()).get(0));
        return report;
    }

    @Transactional
    public Object replace(long company,long user,long purchase,JsonNode body) {
        PurchaseRoute.load(db,company).requireBuyer(user);
        Input input=input(body,true);
        catalog.lock(company);
        var current=get(company,purchase);
        int v=integer(body,"version"); version(current,v);
        if(!current.get("status").equals("DRAFT")) throw error(409,"INVALID_STATUS_TRANSITION");
        var lines=quote(company,input);var sum=total(lines);
        var existing=(List<?>)current.get("items");
        boolean same=current.get("supplierId").equals(String.valueOf(input.supplierId())) && existing.size()==lines.size();
        for(int i=0;same && i<lines.size();i++) {
            var row=(Map<?,?>)existing.get(i);var q=lines.get(i);
            same=row.get("productId").equals(String.valueOf(q.item().productId())) && row.get("quantity").equals(q.item().quantity())
                && Objects.equals(row.get("recommendationId"),Objects.toString(q.item().recommendationId(),null))
                && row.get("price").equals(q.price().toPlainString()) && row.get("deliveryDays").equals(q.days())
                && row.get("minOrder").equals(q.minimum());
        }
        if(same) return current;
        db.update("DELETE FROM purchase_item WHERE purchase_id=?",purchase);
        write(company,purchase,lines);
        db.update("UPDATE purchase SET supplier_id=?,total_cost=?,version=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",input.supplierId(),sum,next(v),purchase);
        return get(company,purchase);
    }

    public Object route(long company,long user) {
        return PurchaseRoute.load(db,company).view(user);
    }

    @Transactional
    public Object decide(long company,long user,long purchase,JsonNode body) {
        fields(body,"decision","version");
        var route=PurchaseRoute.load(db,company);
        if (route.managerId()!=user) throw error(403,"FORBIDDEN");
        String decision=str(body,"decision",8,false);
        int v=integer(body,"version");
        if (v<1 || !Set.of("APPROVED","REJECTED").contains(decision)) throw error(422,"VALIDATION_ERROR");
        catalog.lock(company);
        var current=get(company,purchase);
        if (!String.valueOf(user).equals(current.get("approverId"))) throw error(403,"FORBIDDEN");
        version(current,v);
        if (!"PENDING".equals(current.get("approval")) || !"CREATED".equals(current.get("status")))
            throw error(409,"INVALID_STATUS_TRANSITION");
        boolean approved="APPROVED".equals(decision);
        db.update("""
            UPDATE purchase SET approval=?,status=?,version=?,updated_at=CURRENT_TIMESTAMP
            WHERE company_id=? AND id=?
            """,decision,approved?"CREATED":"CANCELLED",next(v),company,purchase);
        route.notify(db,company,purchase,next(v),route.buyerId(),approved?"согласована":"отклонена");
        return get(company,purchase);
    }

    @Transactional
    public Object transition(long company,long user,long purchase,JsonNode body) {
        var route=PurchaseRoute.load(db,company);
        route.requireBuyer(user);
        fields(body,"status","version");
        catalog.lock(company);
        var current=get(company,purchase);
        int v=integer(body,"version");version(current,v);
        Status from=Status.valueOf((String)current.get("status")),to;
        try { to=Status.valueOf(str(body,"status",12,false)); } catch(IllegalArgumentException ex) { throw error(422,"VALIDATION_ERROR"); }
        if(from==to) return current;
        boolean allowed=switch(from) {
            case DRAFT -> to==Status.CREATED || to==Status.CANCELLED;
            case CREATED -> to==Status.ORDERED || to==Status.CANCELLED;
            case ORDERED -> to==Status.RECEIVED || to==Status.CANCELLED;
            default -> false;
        };
        if(!allowed) throw error(409,"INVALID_STATUS_TRANSITION");
        if(route.enabled()) {
            if(to==Status.ORDERED && !"APPROVED".equals(current.get("approval")))
                throw error(409,"INVALID_STATUS_TRANSITION");
            if(to==Status.CREATED)
                db.update("UPDATE purchase SET approval='PENDING',approver_id=? WHERE id=?",route.managerId(),purchase);
            if(to==Status.CANCELLED && "PENDING".equals(current.get("approval")))
                db.update("UPDATE purchase SET approval=NULL,approver_id=NULL WHERE id=?",purchase);
            String text=switch(to) {
                case CREATED -> "ожидает вашего решения";
                case ORDERED -> "передана поставщику";
                case RECEIVED -> "получена на складе";
                case CANCELLED -> "отменена закупщиком";
                default -> throw error(409,"INVALID_STATUS_TRANSITION");
            };
            route.notify(db,company,purchase,next(v),route.managerId(),text);
        }
        if(to==Status.RECEIVED) {
            for(var line:db.queryForList("SELECT product_id,quantity FROM purchase_item WHERE purchase_id=? ORDER BY product_id",purchase)) {
                int qty=(int)line.get("quantity");
                int changed=db.update("""
                        UPDATE inventory SET quantity=quantity+?,version=version+1,updated_at=CURRENT_TIMESTAMP
                        WHERE company_id=? AND product_id=? AND quantity<=? AND version<2147483647
                        """,qty,company,line.get("product_id"),Integer.MAX_VALUE-qty);
                if(changed!=1) throw error(422,"NUMERIC_OVERFLOW");
            }
        }
        if(from==Status.ORDERED || to==Status.ORDERED) catalog.revision(company);
        String received=to==Status.RECEIVED?",received_at=CURRENT_TIMESTAMP":"";
        db.update("UPDATE purchase SET status=?,version=?,updated_at=CURRENT_TIMESTAMP"+received+" WHERE id=?",to.name(),next(v),purchase);
        return get(company,purchase);
    }
}
