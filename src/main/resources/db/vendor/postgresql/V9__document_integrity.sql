ALTER TABLE analytics_snapshot DROP CONSTRAINT analytics_snapshot_company_id_fkey;
ALTER TABLE analytics_snapshot ADD CONSTRAINT analytics_snapshot_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE app_user DROP CONSTRAINT app_user_company_id_fkey;
ALTER TABLE app_user ADD CONSTRAINT app_user_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE calculation_job DROP CONSTRAINT calculation_job_company_id_fkey;
ALTER TABLE calculation_job ADD CONSTRAINT calculation_job_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE calculation_job DROP CONSTRAINT calculation_job_company_id_snapshot_id_fkey;
ALTER TABLE calculation_job ADD CONSTRAINT calculation_job_company_id_snapshot_id_fkey
    FOREIGN KEY (company_id, snapshot_id) REFERENCES analytics_snapshot(company_id, id) ON DELETE RESTRICT;
ALTER TABLE calculation_request DROP CONSTRAINT calculation_request_company_id_job_id_fkey;
ALTER TABLE calculation_request ADD CONSTRAINT calculation_request_company_id_job_id_fkey
    FOREIGN KEY (company_id, job_id) REFERENCES calculation_job(company_id, id) ON DELETE CASCADE;
ALTER TABLE calculation_request DROP CONSTRAINT calculation_request_user_id_fkey;
ALTER TABLE calculation_request ADD CONSTRAINT calculation_request_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT;
ALTER TABLE calculation_request DROP CONSTRAINT fk_calculation_request_author;
ALTER TABLE calculation_request ADD CONSTRAINT fk_calculation_request_author
    FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT;
ALTER TABLE import_job DROP CONSTRAINT fk_import_company_author;
ALTER TABLE import_job ADD CONSTRAINT fk_import_company_author
    FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT;
ALTER TABLE import_job DROP CONSTRAINT import_job_company_id_fkey;
ALTER TABLE import_job ADD CONSTRAINT import_job_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE import_job DROP CONSTRAINT import_job_user_id_fkey;
ALTER TABLE import_job ADD CONSTRAINT import_job_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT;
ALTER TABLE import_row_error DROP CONSTRAINT import_row_error_job_id_fkey;
ALTER TABLE import_row_error ADD CONSTRAINT import_row_error_job_id_fkey
    FOREIGN KEY (job_id) REFERENCES import_job(id) ON DELETE CASCADE;
ALTER TABLE inventory DROP CONSTRAINT inventory_company_id_product_id_fkey;
ALTER TABLE inventory ADD CONSTRAINT inventory_company_id_product_id_fkey
    FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE CASCADE;
ALTER TABLE product DROP CONSTRAINT preferred_supplier_offer;
ALTER TABLE product ADD CONSTRAINT preferred_supplier_offer
    FOREIGN KEY (company_id, id, preferred_supplier_id) REFERENCES supplier_product(company_id, product_id, supplier_id) ON DELETE RESTRICT;
ALTER TABLE product DROP CONSTRAINT product_company_id_fkey;
ALTER TABLE product ADD CONSTRAINT product_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE purchase DROP CONSTRAINT fk_purchase_company_author;
ALTER TABLE purchase ADD CONSTRAINT fk_purchase_company_author
    FOREIGN KEY (company_id, created_by_user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT;
ALTER TABLE purchase DROP CONSTRAINT purchase_company_id_fkey;
ALTER TABLE purchase ADD CONSTRAINT purchase_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE purchase DROP CONSTRAINT purchase_company_id_supplier_id_fkey;
ALTER TABLE purchase ADD CONSTRAINT purchase_company_id_supplier_id_fkey
    FOREIGN KEY (company_id, supplier_id) REFERENCES supplier(company_id, id) ON DELETE RESTRICT;
ALTER TABLE purchase DROP CONSTRAINT purchase_created_by_user_id_fkey;
ALTER TABLE purchase ADD CONSTRAINT purchase_created_by_user_id_fkey
    FOREIGN KEY (created_by_user_id) REFERENCES app_user(id) ON DELETE RESTRICT;
ALTER TABLE purchase_item DROP CONSTRAINT purchase_item_company_id_product_id_fkey;
ALTER TABLE purchase_item ADD CONSTRAINT purchase_item_company_id_product_id_fkey
    FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT;
ALTER TABLE purchase_item DROP CONSTRAINT purchase_item_company_id_purchase_id_fkey;
ALTER TABLE purchase_item ADD CONSTRAINT purchase_item_company_id_purchase_id_fkey
    FOREIGN KEY (company_id, purchase_id) REFERENCES purchase(company_id, id) ON DELETE CASCADE;
ALTER TABLE purchase_item DROP CONSTRAINT purchase_item_recommendation_id_fkey;
ALTER TABLE purchase_item ADD CONSTRAINT purchase_item_recommendation_id_fkey
    FOREIGN KEY (recommendation_id) REFERENCES recommendation(id) ON DELETE RESTRICT;
ALTER TABLE purchase_request DROP CONSTRAINT fk_purchase_request_author;
ALTER TABLE purchase_request ADD CONSTRAINT fk_purchase_request_author
    FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT;
ALTER TABLE purchase_request DROP CONSTRAINT purchase_request_company_id_purchase_id_fkey;
ALTER TABLE purchase_request ADD CONSTRAINT purchase_request_company_id_purchase_id_fkey
    FOREIGN KEY (company_id, purchase_id) REFERENCES purchase(company_id, id) ON DELETE CASCADE;
ALTER TABLE purchase_request DROP CONSTRAINT purchase_request_user_id_fkey;
ALTER TABLE purchase_request ADD CONSTRAINT purchase_request_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT;
ALTER TABLE recommendation DROP CONSTRAINT recommendation_snapshot_id_fkey;
ALTER TABLE recommendation ADD CONSTRAINT recommendation_snapshot_id_fkey
    FOREIGN KEY (snapshot_id) REFERENCES analytics_snapshot(id) ON DELETE CASCADE;
ALTER TABLE sale DROP CONSTRAINT sale_company_id_product_id_fkey;
ALTER TABLE sale ADD CONSTRAINT sale_company_id_product_id_fkey
    FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT;
ALTER TABLE supplier DROP CONSTRAINT supplier_company_id_fkey;
ALTER TABLE supplier ADD CONSTRAINT supplier_company_id_fkey
    FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT;
ALTER TABLE supplier_product DROP CONSTRAINT supplier_product_company_id_product_id_fkey;
ALTER TABLE supplier_product ADD CONSTRAINT supplier_product_company_id_product_id_fkey
    FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT;
ALTER TABLE supplier_product DROP CONSTRAINT supplier_product_company_id_supplier_id_fkey;
ALTER TABLE supplier_product ADD CONSTRAINT supplier_product_company_id_supplier_id_fkey
    FOREIGN KEY (company_id, supplier_id) REFERENCES supplier(company_id, id) ON DELETE RESTRICT;

-- Column descriptions are also visible in PostgreSQL metadata and database clients.
COMMENT ON COLUMN analytics_snapshot.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN analytics_snapshot.company_id IS 'Организация-владелец';
COMMENT ON COLUMN analytics_snapshot.data_revision IS 'Номер ревизии данных организации';
COMMENT ON COLUMN analytics_snapshot.as_of_date IS 'Расчётная дата UTC';
COMMENT ON COLUMN analytics_snapshot.calculated_at IS 'Время расчёта снимка';
COMMENT ON COLUMN app_user.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN app_user.company_id IS 'Организация-владелец';
COMMENT ON COLUMN app_user.name IS 'Отображаемое название или имя пользователя';
COMMENT ON COLUMN app_user.email IS 'Адрес для входа';
COMMENT ON COLUMN app_user.password_hash IS 'Хеш пароля';
COMMENT ON COLUMN app_user.created_at IS 'Время создания';
COMMENT ON COLUMN auth_rate_limit.bucket IS 'Ключ группы попыток входа';
COMMENT ON COLUMN auth_rate_limit.window_start IS 'Начало окна ограничения попыток';
COMMENT ON COLUMN auth_rate_limit.attempts IS 'Количество попыток';
COMMENT ON COLUMN calculation_job.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN calculation_job.company_id IS 'Организация-владелец';
COMMENT ON COLUMN calculation_job.data_revision IS 'Номер ревизии данных организации';
COMMENT ON COLUMN calculation_job.as_of_date IS 'Расчётная дата UTC';
COMMENT ON COLUMN calculation_job.status IS 'Состояние задания или закупки';
COMMENT ON COLUMN calculation_job.snapshot_id IS 'Ссылка на снимок аналитики';
COMMENT ON COLUMN calculation_job.error_code IS 'Код ошибки задания';
COMMENT ON COLUMN calculation_job.trace_id IS 'Идентификатор диагностики';
COMMENT ON COLUMN calculation_job.created_at IS 'Время создания';
COMMENT ON COLUMN calculation_job.finished_at IS 'Время завершения';
COMMENT ON COLUMN calculation_request.company_id IS 'Организация-владелец';
COMMENT ON COLUMN calculation_request.user_id IS 'Пользователь, инициировавший операцию';
COMMENT ON COLUMN calculation_request.request_key IS 'UUID для распознавания повторного запроса';
COMMENT ON COLUMN calculation_request.job_id IS 'Задание';
COMMENT ON COLUMN calculation_request.initial_status IS 'Статус при первом ответе';
COMMENT ON COLUMN company.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN company.name IS 'Отображаемое название или имя пользователя';
COMMENT ON COLUMN company.created_at IS 'Время создания';
COMMENT ON COLUMN company.data_revision IS 'Номер ревизии данных организации';
COMMENT ON COLUMN import_job.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN import_job.company_id IS 'Организация-владелец';
COMMENT ON COLUMN import_job.user_id IS 'Пользователь, инициировавший операцию';
COMMENT ON COLUMN import_job.request_key IS 'UUID для распознавания повторного запроса';
COMMENT ON COLUMN import_job.digest IS 'SHA-256 исходного файла';
COMMENT ON COLUMN import_job.file_name IS 'Имя файла';
COMMENT ON COLUMN import_job.contents IS 'Исходные байты файла';
COMMENT ON COLUMN import_job.import_type IS 'Тип загруженного CSV';
COMMENT ON COLUMN import_job.status IS 'Состояние задания или закупки';
COMMENT ON COLUMN import_job.total_rows IS 'Число непустых строк данных';
COMMENT ON COLUMN import_job.processed_rows IS 'Количество обработанных строк';
COMMENT ON COLUMN import_job.created_count IS 'Строки, создавшие данные';
COMMENT ON COLUMN import_job.updated_count IS 'Строки, изменившие данные';
COMMENT ON COLUMN import_job.unchanged_count IS 'Строки без изменений';
COMMENT ON COLUMN import_job.error_count IS 'Строки с ошибкой';
COMMENT ON COLUMN import_job.error_code IS 'Код ошибки задания';
COMMENT ON COLUMN import_job.trace_id IS 'Идентификатор диагностики';
COMMENT ON COLUMN import_job.created_at IS 'Время создания';
COMMENT ON COLUMN import_job.finished_at IS 'Время завершения';
COMMENT ON COLUMN import_row_error.job_id IS 'Задание';
COMMENT ON COLUMN import_row_error.row_number IS 'Номер логической строки CSV';
COMMENT ON COLUMN import_row_error.field IS 'Поле с ошибкой';
COMMENT ON COLUMN import_row_error.code IS 'Машинный код ошибки строки';
COMMENT ON COLUMN inventory.product_id IS 'Идентификатор товара';
COMMENT ON COLUMN inventory.company_id IS 'Организация-владелец';
COMMENT ON COLUMN inventory.quantity IS 'Количество единиц';
COMMENT ON COLUMN inventory.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN inventory.updated_at IS 'Время последнего изменения';
COMMENT ON COLUMN product.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN product.company_id IS 'Организация-владелец';
COMMENT ON COLUMN product.sku IS 'Артикул';
COMMENT ON COLUMN product.name IS 'Отображаемое название или имя пользователя';
COMMENT ON COLUMN product.category IS 'Категория товара';
COMMENT ON COLUMN product.preferred_supplier_id IS 'Выбранный поставщик товара';
COMMENT ON COLUMN product.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN product.created_at IS 'Время создания';
COMMENT ON COLUMN product.updated_at IS 'Время последнего изменения';
COMMENT ON COLUMN purchase.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN purchase.company_id IS 'Организация-владелец';
COMMENT ON COLUMN purchase.created_by_user_id IS 'Автор закупки';
COMMENT ON COLUMN purchase.supplier_id IS 'Поставщик';
COMMENT ON COLUMN purchase.status IS 'Состояние задания или закупки';
COMMENT ON COLUMN purchase.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN purchase.total_cost IS 'Стоимость закупки, руб.';
COMMENT ON COLUMN purchase.currency IS 'Валюта закупки';
COMMENT ON COLUMN purchase.created_at IS 'Время создания';
COMMENT ON COLUMN purchase.updated_at IS 'Время последнего изменения';
COMMENT ON COLUMN purchase.received_at IS 'Время оприходования';
COMMENT ON COLUMN purchase_item.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN purchase_item.company_id IS 'Организация-владелец';
COMMENT ON COLUMN purchase_item.purchase_id IS 'Закупка';
COMMENT ON COLUMN purchase_item.product_id IS 'Идентификатор товара';
COMMENT ON COLUMN purchase_item.recommendation_id IS 'Исходная рекомендация';
COMMENT ON COLUMN purchase_item.quantity IS 'Количество единиц';
COMMENT ON COLUMN purchase_item.price IS 'Цена единицы, руб.';
COMMENT ON COLUMN purchase_item.line_total IS 'Сумма позиции, руб.';
COMMENT ON COLUMN purchase_item.delivery_days IS 'Срок доставки в днях';
COMMENT ON COLUMN purchase_item.min_order IS 'Минимальная партия, шт.';
COMMENT ON COLUMN purchase_request.company_id IS 'Организация-владелец';
COMMENT ON COLUMN purchase_request.user_id IS 'Пользователь, инициировавший операцию';
COMMENT ON COLUMN purchase_request.request_key IS 'UUID для распознавания повторного запроса';
COMMENT ON COLUMN purchase_request.purchase_id IS 'Закупка';
COMMENT ON COLUMN purchase_request.body IS 'Каноническое тело запроса';
COMMENT ON COLUMN purchase_request.response IS 'Исходный JSON-ответ для повторной отправки';
COMMENT ON COLUMN recommendation.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN recommendation.snapshot_id IS 'Ссылка на снимок аналитики';
COMMENT ON COLUMN recommendation.product_id IS 'Идентификатор товара';
COMMENT ON COLUMN recommendation.priority IS 'Числовой порядок сортировки статусов рекомендации';
COMMENT ON COLUMN recommendation.quantity IS 'Количество единиц';
COMMENT ON COLUMN recommendation.cost IS 'Оценка стоимости рекомендации, руб.';
COMMENT ON COLUMN recommendation.potential_stockout IS 'Запаса меньше срока поставки';
COMMENT ON COLUMN recommendation.payload IS 'Сохранённые показатели рекомендации в JSON';
COMMENT ON COLUMN revoked_session.sid IS 'Идентификатор отозванной сессии';
COMMENT ON COLUMN revoked_session.expires_at IS 'Время истечения токена';
COMMENT ON COLUMN sale.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN sale.company_id IS 'Организация-владелец';
COMMENT ON COLUMN sale.product_id IS 'Идентификатор товара';
COMMENT ON COLUMN sale.sale_date IS 'Календарный день продажи';
COMMENT ON COLUMN sale.quantity IS 'Количество единиц';
COMMENT ON COLUMN sale.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN sale.created_at IS 'Время создания';
COMMENT ON COLUMN supplier.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN supplier.company_id IS 'Организация-владелец';
COMMENT ON COLUMN supplier.name IS 'Отображаемое название или имя пользователя';
COMMENT ON COLUMN supplier.normalized_name IS 'Ключ имени поставщика для поиска и уникальности';
COMMENT ON COLUMN supplier.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN supplier.created_at IS 'Время создания';
COMMENT ON COLUMN supplier_product.id IS 'Первичный идентификатор записи';
COMMENT ON COLUMN supplier_product.company_id IS 'Организация-владелец';
COMMENT ON COLUMN supplier_product.supplier_id IS 'Поставщик';
COMMENT ON COLUMN supplier_product.product_id IS 'Идентификатор товара';
COMMENT ON COLUMN supplier_product.price IS 'Цена единицы, руб.';
COMMENT ON COLUMN supplier_product.delivery_days IS 'Срок доставки в днях';
COMMENT ON COLUMN supplier_product.min_order IS 'Минимальная партия, шт.';
COMMENT ON COLUMN supplier_product.version IS 'Версия записи для конкурентной записи';
COMMENT ON COLUMN supplier_product.created_at IS 'Время создания';
