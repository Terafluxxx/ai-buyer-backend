package ru.aibuyer.mvp.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.aibuyer.mvp.auth.ApiError;
import ru.aibuyer.mvp.auth.ApiException;
import ru.aibuyer.mvp.catalog.CatalogService;

@Service
public class AnalyticsService {
    static final Map<String,Object> POLICY = Map.of("salesWindowDays",30,"safetyDays",7,"coverageDays",30,
            "fallbackDeliveryDays",7,"currency","RUB","timezone","UTC");
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final org.springframework.transaction.support.TransactionTemplate publication;
    private final RecommendationCalculator calculator = new RecommendationCalculator();

    AnalyticsService(JdbcTemplate db,ObjectMapper json,org.springframework.transaction.PlatformTransactionManager tm) {
        this.db=db; this.json=json;
        publication=new org.springframework.transaction.support.TransactionTemplate(tm);
    }

    private static ApiException missing() { return new ApiException(404,"RESOURCE_NOT_FOUND","Запись не найдена"); }
    static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    static ApiException bad() { return new ApiException(400,"BAD_REQUEST","Некорректный параметр запроса"); }

    record Job(String id,String status,String snapshotId,ApiError error,Instant createdAt,Instant finishedAt) {}
    private Job job(ResultSet r,int index) throws SQLException {
        String code=r.getString("error_code");
        var finished=r.getTimestamp("finished_at");
        return new Job(r.getString("id"),r.getString("status"),r.getString("snapshot_id"),
                code==null ? null : new ApiError(code,code,r.getString("trace_id"),List.of()),
                r.getTimestamp("created_at").toInstant(),finished==null ? null : finished.toInstant());
    }

    Job job(long company,long id) {
        return db.query("SELECT * FROM calculation_job WHERE company_id=? AND id=?",this::job,company,id)
                .stream().findFirst().orElseThrow(AnalyticsService::missing);
    }

    private long insert(String sql,Object... values) {
        var keys=new GeneratedKeyHolder();
        db.update(c->{var p=c.prepareStatement(sql,new String[]{"id"});
            for(int i=0;i<values.length;i++) p.setObject(i+1,values[i]);
            return p;},keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    private int lock(long company) {
        return db.queryForObject("SELECT data_revision FROM company WHERE id=? FOR UPDATE",Integer.class,company);
    }

    @Transactional
    public Job request(long company,long user,UUID key) {
        int revision=lock(company);
        var previous=db.queryForList("SELECT job_id,initial_status FROM calculation_request WHERE company_id=? AND user_id=? AND request_key=?",company,user,key);
        if (!previous.isEmpty()) {
            var entry=previous.get(0);
            var original=job(company,((Number)entry.get("job_id")).longValue());
            return new Job(original.id(),(String)entry.get("initial_status"),null,null,original.createdAt(),null);
        }
        var active=db.queryForList("SELECT id FROM calculation_job WHERE company_id=? AND status IN ('QUEUED','RUNNING') ORDER BY id",Long.class,company);
        long id=active.isEmpty()?newJob(company,revision,today()):active.get(0);
        Job result=job(company,id);
        db.update("INSERT INTO calculation_request(company_id,user_id,request_key,job_id,initial_status) VALUES(?,?,?,?,?)",company,user,key,id,result.status());
        return result;
    }

    private long newJob(long company,int revision,LocalDate day) {
        return insert("INSERT INTO calculation_job(company_id,data_revision,as_of_date) VALUES(?,?,?)",company,revision,day);
    }

    private static final String DUE = """
        NOT EXISTS (SELECT 1 FROM import_job i WHERE i.company_id=c.id AND i.status IN ('QUEUED','RUNNING'))
        AND NOT EXISTS (SELECT 1 FROM calculation_job j WHERE j.company_id=c.id AND
          (j.status IN ('QUEUED','RUNNING') OR (j.data_revision=c.data_revision AND j.as_of_date=?)))
        """;
    List<Long> due(LocalDate day) {
        return db.queryForList("SELECT c.id FROM company c WHERE "+DUE+" ORDER BY c.id LIMIT 32",Long.class,day);
    }
    @Transactional
    public void enqueueIfDue(long company,LocalDate day) {
        int revision=lock(company);
        if (!db.queryForList("SELECT c.id FROM company c WHERE c.id=? AND "+DUE,Long.class,company,day).isEmpty())
            newJob(company,revision,day);
    }

    record Pending(long id,long company) {}
    List<Pending> pending() {
        return db.query("SELECT id,company_id FROM calculation_job WHERE status IN ('QUEUED','RUNNING') ORDER BY id LIMIT 32",
                (r,i)->new Pending(r.getLong(1),r.getLong(2)));
    }

    void markRunning(Pending job) {
        db.update("UPDATE calculation_job SET status='RUNNING' WHERE id=? AND status='QUEUED'",job.id());
    }

    public void calculate(Pending job) {
        LocalDate day=today();
        int revision=db.queryForObject("SELECT data_revision FROM company WHERE id=?",Integer.class,job.company());
        String sql="""
            SELECT p.id,p.sku,p.name,p.preferred_supplier_id,i.quantity,o.price,o.delivery_days,o.min_order,
                   COALESCE(s.sold,0) AS sold,COALESCE(orders.incoming,0) AS incoming
              FROM product p JOIN inventory i ON i.company_id=p.company_id AND i.product_id=p.id
              LEFT JOIN supplier_product o ON o.company_id=p.company_id AND o.product_id=p.id AND o.supplier_id=p.preferred_supplier_id
              LEFT JOIN (SELECT product_id,SUM(CAST(quantity AS BIGINT)) AS sold FROM sale
                         WHERE company_id=? AND sale_date BETWEEN ? AND ? GROUP BY product_id) s ON s.product_id=p.id
              LEFT JOIN (SELECT it.product_id,SUM(CAST(it.quantity AS BIGINT)) AS incoming FROM purchase po
                         JOIN purchase_item it ON it.purchase_id=po.id WHERE po.company_id=? AND po.status='ORDERED'
                         GROUP BY it.product_id) orders ON orders.product_id=p.id
             WHERE p.company_id=?
            """;
        var rows=db.query(sql,(r,index)->calculateRow(r),
                job.company(),day.minusDays(30),day.minusDays(1),job.company(),job.company());
        var budget=rows.stream().map(Row::cost).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
        if (budget.compareTo(new BigDecimal("999999999999.99"))>0) throw new ArithmeticException("NUMERIC_OVERFLOW");
        publication.executeWithoutResult(tx->{
            // A concurrent write invalidates the calculation. Leave the job pending for the next poll.
            if (lock(job.company())!=revision || !day.equals(today())) return;
            if(db.update("UPDATE calculation_job SET data_revision=?,as_of_date=? WHERE id=? AND status IN ('QUEUED','RUNNING')",
                    revision,day,job.id())==0) return;
            long snapshot=insert("INSERT INTO analytics_snapshot(company_id,data_revision,as_of_date) VALUES(?,?,?)",job.company(),revision,day);
            db.batchUpdate("INSERT INTO recommendation(snapshot_id,product_id,priority,quantity,cost,potential_stockout,payload) VALUES(?,?,?,?,?,?,?)",
                    rows,256,(p,row)->{
                        p.setLong(1,snapshot);p.setLong(2,row.product());p.setInt(3,row.priority());p.setInt(4,row.quantity());
                        p.setBigDecimal(5,row.cost());p.setBoolean(6,row.stockout());
                        p.setString(7,row.payload().put("snapshotId",Long.toString(snapshot)).toString());
                    });
            db.update("UPDATE calculation_job SET status='COMPLETED',snapshot_id=?,finished_at=CURRENT_TIMESTAMP WHERE id=?",snapshot,job.id());
        });
    }

    private record Row(long product,int priority,int quantity,BigDecimal cost,boolean stockout,ObjectNode payload) {}
    private Row calculateRow(ResultSet r) throws SQLException {
        int stock=r.getInt("quantity");
        long sales=r.getLong("sold");
        Integer lead=r.getObject("delivery_days",Integer.class), minimum=r.getObject("min_order",Integer.class);
        BigDecimal price=r.getBigDecimal("price");
        long incoming=r.getLong("incoming");
        if(incoming>9007199254740991L) throw new ArithmeticException("NUMERIC_OVERFLOW");
        var result=calculator.calculate(sales,stock,lead,minimum,price,incoming);
        ObjectNode data=json.valueToTree(result);
        data.put("sku",r.getString("sku")).put("productName",r.getString("name"))
                .put("productId",r.getString("id"))
                .put("supplierId",r.getString("preferred_supplier_id")).put("price",price==null?null:price.toPlainString())
                .put("deliveryDays",lead==null?7:lead).put("minOrder",minimum==null?1:minimum).put("currentStock",stock)
                .put("salesQuantity",sales).put("incomingQuantity",incoming);
        boolean stockout=(long)stock*30 < sales*(lead==null?7:lead);
        return new Row(r.getLong("id"),result.status().ordinal(),result.recommendedQuantity(),
                result.estimatedCost()==null?null:new BigDecimal(result.estimatedCost()),stockout,data);
    }

    void failed(Pending job,String code) {
        db.update("UPDATE calculation_job SET status='FAILED',error_code=?,trace_id=?,finished_at=CURRENT_TIMESTAMP WHERE id=? AND status IN ('RUNNING','QUEUED')",
                code,UUID.randomUUID().toString(),job.id());
    }

    private ObjectNode item(ResultSet r,int index) throws SQLException {
        try { return ((ObjectNode)json.readTree(r.getString("payload"))).put("id",r.getString("id")); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    ObjectNode detail(long company,long id) {
        return db.query("SELECT r.id,r.payload FROM recommendation r JOIN analytics_snapshot s ON s.id=r.snapshot_id WHERE s.company_id=? AND r.id=?",
                this::item,company,id).stream().findFirst().orElseThrow(AnalyticsService::missing);
    }

    record Snapshot(String id,LocalDate asOfDate,LocalDate periodFrom,LocalDate periodTo,Instant calculatedAt,int dataRevision,boolean isStale,Map<String,Object> policy) {}
    private Snapshot snapshot(long company,String explicit) {
        var args=new ArrayList<Object>(); args.add(company);
        String sql="SELECT s.*,c.data_revision AS current_revision FROM analytics_snapshot s JOIN company c ON c.id=s.company_id WHERE c.id=?";
        if (explicit!=null) { sql+=" AND s.id=?"; args.add(CatalogService.id(explicit)); }
        return db.query(sql+" ORDER BY s.id DESC LIMIT 1",(r,i)->{
            var day=r.getDate("as_of_date").toLocalDate(); int revision=r.getInt("data_revision");
            return new Snapshot(r.getString("id"),day,day.minusDays(30),day.minusDays(1),r.getTimestamp("calculated_at").toInstant(),revision,
                    !day.equals(today()) || revision!=r.getInt("current_revision"),POLICY);
        },args.toArray()).stream().findFirst().orElseThrow(()->explicit==null?
                new ApiException(409,"ANALYTICS_NOT_READY","Первый снимок ещё не готов"):missing());
    }

    Object recommendations(long company,Map<String,String> q) {
        var snap=snapshot(company,q.get("snapshotId"));
        String where=" FROM recommendation WHERE snapshot_id=?";
        var args=new ArrayList<Object>();args.add(Long.parseLong(snap.id()));
        String purchasable=q.getOrDefault("onlyPurchasable","true");
        if (purchasable.equals("true")) where+=" AND quantity>0";
        else if (!purchasable.equals("false")) throw bad();
        if(q.containsKey("status")) {
            try { args.add(RecommendationCalculator.Status.valueOf(q.get("status")).ordinal()); }
            catch(IllegalArgumentException ex) { throw bad(); }
            where+=" AND priority=?";
        }
        if(q.containsKey("productId")) {
            long id=CatalogService.id(q.get("productId"));
            if (db.queryForObject("SELECT COUNT(*) FROM product WHERE company_id=? AND id=?",Integer.class,company,id)==0 &&
                    db.queryForObject("SELECT COUNT(*) FROM recommendation WHERE snapshot_id=? AND product_id=?",Integer.class,Long.parseLong(snap.id()),id)==0)
                throw missing();
            where+=" AND product_id=?"; args.add(id);
        }
        int page=CatalogService.number(q.get("page"),0),size=CatalogService.number(q.get("size"),20);
        if(size<1 || size>100) throw bad();
        int total=db.queryForObject("SELECT COUNT(*)"+where,Integer.class,args.toArray());
        args.add(size);args.add((long)page*size);
        var items=db.query("SELECT id,payload"+where+" ORDER BY priority,product_id LIMIT ? OFFSET ?",this::item,args.toArray());
        return Map.of("items",items,"totalElements",total,"totalPages",(total+(long)size-1)/size,"size",size,"page",page,"snapshot",snap);
    }

    Object dashboard(long company) {
        var snap=snapshot(company,null); long id=Long.parseLong(snap.id());
        Map<String,Object> out=db.queryForObject("""
            SELECT COUNT(*), COUNT(CASE WHEN priority=0 THEN 1 END),COUNT(CASE WHEN quantity>0 THEN 1 END),
                   COUNT(CASE WHEN potential_stockout THEN 1 END), COALESCE(SUM(cost),0),
                   COUNT(CASE WHEN quantity>0 AND cost IS NULL THEN 1 END) FROM recommendation WHERE snapshot_id=?
            """,(r,i)->new LinkedHashMap<>(Map.of("totalProducts",r.getInt(1),"criticalProducts",r.getInt(2),
                "productsToPurchase",r.getInt(3),"potentialStockouts",r.getInt(4),"recommendedBudget",r.getBigDecimal(5).setScale(2).toPlainString(),
                "unpricedRecommendations",r.getInt(6))),id);
        String select="SELECT id,payload FROM recommendation WHERE snapshot_id=? AND ";
        String order=" ORDER BY priority,product_id LIMIT 10";
        out.put("snapshot",snap);
        out.put("criticalItems",db.query(select+"priority=0"+order,this::item,id));
        out.put("recommendations",db.query(select+"quantity>0"+order,this::item,id));
        return out;
    }
}
