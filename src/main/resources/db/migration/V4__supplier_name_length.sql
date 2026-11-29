-- Count Unicode characters consistently on PostgreSQL and on H2.
ALTER TABLE supplier ALTER COLUMN name TYPE TEXT;
ALTER TABLE supplier ADD CONSTRAINT supplier_name_length
    CHECK (REGEXP_LIKE(name, '(?s)^.{1,255}$'));
