package ru.aibuyer.mvp.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import static ru.aibuyer.mvp.catalog.CatalogService.error;

record PurchaseRoute(long buyerId, long managerId, String buyer, String manager) {
    record View(String role, String buyer, String manager) {}

    static PurchaseRoute load(JdbcTemplate db, long company) {
        return db.query("""
            SELECT r.buyer_id, r.manager_id, b.name, m.name
            FROM purchase_route r JOIN app_user b ON b.id=r.buyer_id JOIN app_user m ON m.id=r.manager_id
            WHERE r.company_id=?
            """, (rs,i) -> new PurchaseRoute(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4)),
            company).stream().findFirst().orElse(new PurchaseRoute(0,0,null,null));
    }

    boolean enabled() { return managerId != 0; }

    void requireBuyer(long user) {
        if (enabled() && user != buyerId) throw error(403,"FORBIDDEN");
    }

    View view(long user) {
        if (user != managerId) requireBuyer(user);
        return new View(!enabled() ? "SOLO" : user == managerId ? "MANAGER" : "BUYER",buyer,manager);
    }

    void notify(JdbcTemplate db,long company,long purchase,int version,long recipient,String text) {
        if (!enabled()) return;
        db.update("""
            INSERT INTO purchase_event(company_id,purchase_id,purchase_version,recipient_id,message)
            VALUES (?,?,?,?,?)
            """,company,purchase,version,recipient,"Заявка №"+purchase+" "+text);
    }
}
