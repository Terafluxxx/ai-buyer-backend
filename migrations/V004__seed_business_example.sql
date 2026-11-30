-- Only loaded by the teaching configuration, after the application migrations.
WITH org AS (
    INSERT INTO public.company(name) VALUES ('Учебный магазин №5') RETURNING id
), tea AS (
    INSERT INTO public.product(company_id,sku,name,category)
    SELECT id,'LAB5-TEA','Чай учебный','Напитки' FROM org RETURNING id,company_id
), stock AS (
    INSERT INTO public.inventory(product_id,company_id,quantity) SELECT id,company_id,10 FROM tea
)
INSERT INTO public.sale(company_id,product_id,sale_date,quantity)
SELECT company_id,id,DATE '2026-01-10',3 FROM tea;
