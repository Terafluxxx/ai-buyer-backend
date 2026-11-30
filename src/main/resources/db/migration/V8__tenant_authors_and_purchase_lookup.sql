ALTER TABLE app_user ADD CONSTRAINT uq_user_company_id UNIQUE (company_id,id);
ALTER TABLE purchase ADD CONSTRAINT fk_purchase_company_author
    FOREIGN KEY (company_id,created_by_user_id) REFERENCES app_user(company_id,id);
ALTER TABLE import_job ADD CONSTRAINT fk_import_company_author
    FOREIGN KEY (company_id,user_id) REFERENCES app_user(company_id,id);
ALTER TABLE purchase_request ADD CONSTRAINT fk_purchase_request_author
    FOREIGN KEY (company_id,user_id) REFERENCES app_user(company_id,id);
ALTER TABLE calculation_request ADD CONSTRAINT fk_calculation_request_author
    FOREIGN KEY (company_id,user_id) REFERENCES app_user(company_id,id);
CREATE INDEX purchase_by_company_created ON purchase(company_id,created_at DESC,id ASC);
