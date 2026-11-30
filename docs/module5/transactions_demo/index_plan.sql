-- Run in the isolated migrated test database. All sample rows are rolled back.
BEGIN;
INSERT INTO company(name) VALUES ('module5-plan') RETURNING id AS company_id \gset
INSERT INTO app_user(company_id,name,email,password_hash)
VALUES (:company_id,'Plan','plan@example.invalid','fixture') RETURNING id AS author_id \gset
INSERT INTO supplier(company_id,name,normalized_name)
VALUES (:company_id,'Plan','plan') RETURNING id AS supplier_id \gset
INSERT INTO purchase(company_id,created_by_user_id,supplier_id,total_cost,created_at)
SELECT :company_id,:author_id,:supplier_id,0, TIMESTAMPTZ '2026-01-01 00:00:00+00' + n * interval '1 minute'
FROM generate_series(1,10000) AS n;
ANALYZE purchase;
EXPLAIN (ANALYZE, COSTS OFF, TIMING OFF, SUMMARY OFF)
SELECT * FROM purchase WHERE company_id=:company_id ORDER BY created_at DESC,id ASC LIMIT 20;
ROLLBACK;
