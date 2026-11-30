# Словарь данных AI Buyer

Каталог PostgreSQL 17 после V9. Описаны 18 таблиц приложения и учебная accounts. Служебные таблицы flyway_schema_history обеих схем ведёт Flyway. В них записываются версия, описание, имя скрипта, checksum, порядок, длительность и успех исполнения.

## module5_lab.accounts

Учебные счета для тестов атомарности и изоляции.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | integer | нет | — | Первичный идентификатор записи |
| `label` | character varying(64) | нет | — | Название учебного счёта |
| `balance` | numeric(12,2) | нет | — | Баланс учебного счёта |

Ограничения PostgreSQL:

- `accounts_balance_nonnegative` — `CHECK ((balance >= (0)::numeric))`
- `accounts_label_unique` — `UNIQUE (label)`
- `accounts_pkey` — `PRIMARY KEY (id)`

## public.analytics_snapshot

Снимок аналитики организации на дату и ревизию.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `data_revision` | integer | нет | — | Номер ревизии данных организации |
| `as_of_date` | date | нет | — | Расчётная дата UTC |
| `calculated_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время расчёта снимка |

Ограничения PostgreSQL:

- `analytics_snapshot_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `analytics_snapshot_company_id_id_key` — `UNIQUE (company_id, id)`
- `analytics_snapshot_pkey` — `PRIMARY KEY (id)`

## public.app_user

Пользователи и принадлежность к организации.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `name` | character varying(255) | нет | — | Отображаемое название или имя пользователя |
| `email` | character varying(255) | нет | — | Адрес для входа |
| `password_hash` | character varying(100) | нет | — | Хеш пароля |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |

Ограничения PostgreSQL:

- `app_user_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `app_user_email_key` — `UNIQUE (email)`
- `app_user_pkey` — `PRIMARY KEY (id)`
- `uq_user_company_id` — `UNIQUE (company_id, id)`

## public.auth_rate_limit

Счётчики попыток аутентификации.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `bucket` | character varying(100) | нет | — | Ключ группы попыток входа |
| `window_start` | bigint | нет | — | Начало окна ограничения попыток |
| `attempts` | integer | нет | — | Количество попыток |

Ограничения PostgreSQL:

- `auth_rate_limit_attempts_check` — `CHECK ((attempts > 0))`
- `auth_rate_limit_pkey` — `PRIMARY KEY (bucket)`

## public.calculation_job

Очередь и результат пересчёта.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `data_revision` | integer | нет | — | Номер ревизии данных организации |
| `as_of_date` | date | нет | — | Расчётная дата UTC |
| `status` | character varying(10) | нет | 'QUEUED'::character varying | Состояние задания или закупки |
| `snapshot_id` | bigint | да | — | Ссылка на снимок аналитики |
| `error_code` | character varying(80) | да | — | Код ошибки задания |
| `trace_id` | character varying(36) | да | — | Идентификатор диагностики |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |
| `finished_at` | timestamp with time zone | да | — | Время завершения |

Ограничения PostgreSQL:

- `calculation_job_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `calculation_job_company_id_id_key` — `UNIQUE (company_id, id)`
- `calculation_job_company_id_snapshot_id_fkey` — `FOREIGN KEY (company_id, snapshot_id) REFERENCES analytics_snapshot(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `calculation_job_pkey` — `PRIMARY KEY (id)`
- `calculation_job_status_check` — `CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'COMPLETED'::character varying, 'FAILED'::character varying])::text[])))`

## public.calculation_request

Ключи повторных запросов на пересчёт.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `company_id` | bigint | нет | — | Организация-владелец |
| `user_id` | bigint | нет | — | Пользователь, инициировавший операцию |
| `request_key` | uuid | нет | — | UUID для распознавания повторного запроса |
| `job_id` | bigint | нет | — | Задание |
| `initial_status` | character varying(10) | нет | — | Статус при первом ответе |

Ограничения PostgreSQL:

- `calculation_request_company_id_job_id_fkey` — `FOREIGN KEY (company_id, job_id) REFERENCES calculation_job(company_id, id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `calculation_request_pkey` — `PRIMARY KEY (company_id, user_id, request_key)`
- `calculation_request_user_id_fkey` — `FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `fk_calculation_request_author` — `FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.

## public.company

Организации и текущая ревизия данных для аналитики.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `name` | character varying(255) | нет | — | Отображаемое название или имя пользователя |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |
| `data_revision` | integer | нет | 0 | Номер ревизии данных организации |

Ограничения PostgreSQL:

- `company_data_revision_check` — `CHECK ((data_revision >= 0))`
- `company_pkey` — `PRIMARY KEY (id)`

## public.import_job

Загрузка CSV, исходный файл, контрольная позиция и счётчики.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `user_id` | bigint | нет | — | Пользователь, инициировавший операцию |
| `request_key` | uuid | нет | — | UUID для распознавания повторного запроса |
| `digest` | character(64) | нет | — | SHA-256 исходного файла |
| `file_name` | text | нет | — | Имя файла |
| `contents` | bytea | нет | — | Исходные байты файла |
| `import_type` | character varying(12) | нет | — | Тип загруженного CSV |
| `status` | character varying(24) | нет | 'QUEUED'::character varying | Состояние задания или закупки |
| `total_rows` | integer | нет | 0 | Число непустых строк данных |
| `processed_rows` | integer | нет | 0 | Количество обработанных строк |
| `created_count` | integer | нет | 0 | Строки, создавшие данные |
| `updated_count` | integer | нет | 0 | Строки, изменившие данные |
| `unchanged_count` | integer | нет | 0 | Строки без изменений |
| `error_count` | integer | нет | 0 | Строки с ошибкой |
| `error_code` | character varying(80) | да | — | Код ошибки задания |
| `trace_id` | character varying(36) | да | — | Идентификатор диагностики |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |
| `finished_at` | timestamp with time zone | да | — | Время завершения |

Ограничения PostgreSQL:

- `fk_import_company_author` — `FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `import_job_check` — `CHECK (((processed_rows >= 0) AND (processed_rows <= total_rows)))`
- `import_job_check1` — `CHECK ((processed_rows = (((created_count + updated_count) + unchanged_count) + error_count)))`
- `import_job_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `import_job_company_id_user_id_request_key_key` — `UNIQUE (company_id, user_id, request_key)`
- `import_job_import_type_check` — `CHECK (((import_type)::text = ANY ((ARRAY['PRODUCTS'::character varying, 'INVENTORY'::character varying, 'SALES'::character varying, 'SUPPLIERS'::character varying])::text[])))`
- `import_job_pkey` — `PRIMARY KEY (id)`
- `import_job_status_check` — `CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'COMPLETED'::character varying, 'COMPLETED_WITH_ERRORS'::character varying, 'FAILED'::character varying])::text[])))`
- `import_job_total_rows_check` — `CHECK (((total_rows >= 0) AND (total_rows <= 10000)))`
- `import_job_user_id_fkey` — `FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.

## public.import_row_error

Первая ошибка обработки логической строки CSV.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `job_id` | bigint | нет | — | Задание |
| `row_number` | integer | нет | — | Номер логической строки CSV |
| `field` | character varying(100) | нет | — | Поле с ошибкой |
| `code` | character varying(80) | нет | — | Машинный код ошибки строки |

Ограничения PostgreSQL:

- `import_row_error_job_id_fkey` — `FOREIGN KEY (job_id) REFERENCES import_job(id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `import_row_error_pkey` — `PRIMARY KEY (job_id, row_number)`

## public.inventory

Текущий остаток товара и версия записи.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `product_id` | bigint | нет | — | Идентификатор товара |
| `company_id` | bigint | нет | — | Организация-владелец |
| `quantity` | integer | нет | 0 | Количество единиц |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `updated_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время последнего изменения |

Ограничения PostgreSQL:

- `inventory_company_id_product_id_fkey` — `FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `inventory_pkey` — `PRIMARY KEY (product_id)`
- `inventory_quantity_check` — `CHECK ((quantity >= 0))`
- `inventory_version_check` — `CHECK ((version > 0))`

## public.product

Каталог товаров и выбор поставщика.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `sku` | character varying(100) | нет | — | Артикул |
| `name` | character varying(255) | нет | — | Отображаемое название или имя пользователя |
| `category` | character varying(255) | да | — | Категория товара |
| `preferred_supplier_id` | bigint | да | — | Выбранный поставщик товара |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |
| `updated_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время последнего изменения |

Ограничения PostgreSQL:

- `preferred_supplier_offer` — `FOREIGN KEY (company_id, id, preferred_supplier_id) REFERENCES supplier_product(company_id, product_id, supplier_id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `product_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `product_company_id_id_key` — `UNIQUE (company_id, id)`
- `product_company_id_sku_key` — `UNIQUE (company_id, sku)`
- `product_pkey` — `PRIMARY KEY (id)`
- `product_version_check` — `CHECK ((version > 0))`

## public.purchase

Заголовок закупки и её жизненный цикл.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `created_by_user_id` | bigint | нет | — | Автор закупки |
| `supplier_id` | bigint | нет | — | Поставщик |
| `status` | character varying(12) | нет | 'DRAFT'::character varying | Состояние задания или закупки |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `total_cost` | numeric(14,2) | нет | — | Стоимость закупки, руб. |
| `currency` | character(3) | нет | 'RUB'::bpchar | Валюта закупки |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |
| `updated_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время последнего изменения |
| `received_at` | timestamp with time zone | да | — | Время оприходования |

Ограничения PostgreSQL:

- `fk_purchase_company_author` — `FOREIGN KEY (company_id, created_by_user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_check` — `CHECK ((((status)::text = 'RECEIVED'::text) = (received_at IS NOT NULL)))`
- `purchase_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_company_id_id_key` — `UNIQUE (company_id, id)`
- `purchase_company_id_supplier_id_fkey` — `FOREIGN KEY (company_id, supplier_id) REFERENCES supplier(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_created_by_user_id_fkey` — `FOREIGN KEY (created_by_user_id) REFERENCES app_user(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_currency_check` — `CHECK ((currency = 'RUB'::bpchar))`
- `purchase_pkey` — `PRIMARY KEY (id)`
- `purchase_status_check` — `CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'CREATED'::character varying, 'ORDERED'::character varying, 'RECEIVED'::character varying, 'CANCELLED'::character varying])::text[])))`
- `purchase_total_cost_check` — `CHECK ((total_cost >= (0)::numeric))`
- `purchase_version_check` — `CHECK ((version > 0))`

## public.purchase_item

Позиция закупки с зафиксированными условиями поставщика.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `purchase_id` | bigint | нет | — | Закупка |
| `product_id` | bigint | нет | — | Идентификатор товара |
| `recommendation_id` | bigint | да | — | Исходная рекомендация |
| `quantity` | integer | нет | — | Количество единиц |
| `price` | numeric(14,2) | нет | — | Цена единицы, руб. |
| `line_total` | numeric(14,2) | нет | — | Сумма позиции, руб. |
| `delivery_days` | integer | нет | — | Срок доставки в днях |
| `min_order` | integer | нет | — | Минимальная партия, шт. |

Ограничения PostgreSQL:

- `purchase_item_check` — `CHECK ((line_total = (price * (quantity)::numeric)))`
- `purchase_item_check1` — `CHECK (((min_order > 0) AND (quantity >= min_order)))`
- `purchase_item_company_id_product_id_fkey` — `FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_item_company_id_purchase_id_fkey` — `FOREIGN KEY (company_id, purchase_id) REFERENCES purchase(company_id, id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `purchase_item_delivery_days_check` — `CHECK (((delivery_days >= 0) AND (delivery_days <= 365)))`
- `purchase_item_pkey` — `PRIMARY KEY (id)`
- `purchase_item_price_check` — `CHECK ((price >= (0)::numeric))`
- `purchase_item_purchase_id_product_id_key` — `UNIQUE (purchase_id, product_id)`
- `purchase_item_recommendation_id_fkey` — `FOREIGN KEY (recommendation_id) REFERENCES recommendation(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.

## public.purchase_request

Исходный результат создания закупки для идемпотентных повторов.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `company_id` | bigint | нет | — | Организация-владелец |
| `user_id` | bigint | нет | — | Пользователь, инициировавший операцию |
| `request_key` | uuid | нет | — | UUID для распознавания повторного запроса |
| `purchase_id` | bigint | нет | — | Закупка |
| `body` | text | нет | — | Каноническое тело запроса |
| `response` | text | нет | — | Исходный JSON-ответ для повторной отправки |

Ограничения PostgreSQL:

- `fk_purchase_request_author` — `FOREIGN KEY (company_id, user_id) REFERENCES app_user(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `purchase_request_company_id_purchase_id_fkey` — `FOREIGN KEY (company_id, purchase_id) REFERENCES purchase(company_id, id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `purchase_request_pkey` — `PRIMARY KEY (company_id, user_id, request_key)`
- `purchase_request_user_id_fkey` — `FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.

## public.recommendation

Сохранённые показатели покупной потребности по товару.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `snapshot_id` | bigint | нет | — | Ссылка на снимок аналитики |
| `product_id` | bigint | нет | — | Идентификатор товара |
| `priority` | integer | нет | — | Числовой порядок сортировки статусов рекомендации |
| `quantity` | integer | нет | — | Количество единиц |
| `cost` | numeric(14,2) | да | — | Оценка стоимости рекомендации, руб. |
| `potential_stockout` | boolean | нет | — | Запаса меньше срока поставки |
| `payload` | text | нет | — | Сохранённые показатели рекомендации в JSON |

Ограничения PostgreSQL:

- `recommendation_pkey` — `PRIMARY KEY (id)`
- `recommendation_priority_check` — `CHECK (((priority >= 0) AND (priority <= 3)))`
- `recommendation_quantity_check` — `CHECK ((quantity >= 0))`
- `recommendation_snapshot_id_fkey` — `FOREIGN KEY (snapshot_id) REFERENCES analytics_snapshot(id) ON DELETE CASCADE` — подчинённая строка удаляется вместе с родителем.
- `recommendation_snapshot_id_product_id_key` — `UNIQUE (snapshot_id, product_id)`

## public.revoked_session

Отозванные JWT-сессии до истечения срока.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `sid` | character varying(36) | нет | — | Идентификатор отозванной сессии |
| `expires_at` | timestamp with time zone | нет | — | Время истечения токена |

Ограничения PostgreSQL:

- `revoked_session_pkey` — `PRIMARY KEY (sid)`

## public.sale

Объём продаж одного товара за календарный день.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `product_id` | bigint | нет | — | Идентификатор товара |
| `sale_date` | date | нет | — | Календарный день продажи |
| `quantity` | integer | нет | — | Количество единиц |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |

Ограничения PostgreSQL:

- `sale_company_id_product_id_fkey` — `FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `sale_company_id_product_id_sale_date_key` — `UNIQUE (company_id, product_id, sale_date)`
- `sale_pkey` — `PRIMARY KEY (id)`
- `sale_quantity_check` — `CHECK ((quantity >= 0))`
- `sale_version_check` — `CHECK ((version > 0))`

## public.supplier

Справочник поставщиков организации.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `name` | text | нет | — | Отображаемое название или имя пользователя |
| `normalized_name` | text | нет | — | Ключ имени поставщика для поиска и уникальности |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |

Ограничения PostgreSQL:

- `supplier_company_id_fkey` — `FOREIGN KEY (company_id) REFERENCES company(id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `supplier_company_id_id_key` — `UNIQUE (company_id, id)`
- `supplier_company_id_normalized_name_key` — `UNIQUE (company_id, normalized_name)`
- `supplier_name_check` — `CHECK ((TRIM(BOTH FROM name) <> ''::text))`
- `supplier_name_length` — `CHECK (regexp_like(name, '(?s)^.{1,255}$'::text))`
- `supplier_pkey` — `PRIMARY KEY (id)`
- `supplier_version_check` — `CHECK ((version > 0))`

## public.supplier_product

Условия поставщика для конкретного товара.

| Поле | Тип | NULL | По умолчанию | Назначение |
|---|---|---|---|---|
| `id` | bigint | нет | IDENTITY | Первичный идентификатор записи |
| `company_id` | bigint | нет | — | Организация-владелец |
| `supplier_id` | bigint | нет | — | Поставщик |
| `product_id` | bigint | нет | — | Идентификатор товара |
| `price` | numeric(14,2) | нет | — | Цена единицы, руб. |
| `delivery_days` | integer | нет | — | Срок доставки в днях |
| `min_order` | integer | нет | — | Минимальная партия, шт. |
| `version` | integer | нет | 1 | Версия записи для конкурентной записи |
| `created_at` | timestamp with time zone | нет | CURRENT_TIMESTAMP | Время создания |

Ограничения PostgreSQL:

- `supplier_product_company_id_product_id_fkey` — `FOREIGN KEY (company_id, product_id) REFERENCES product(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `supplier_product_company_id_product_id_supplier_id_key` — `UNIQUE (company_id, product_id, supplier_id)`
- `supplier_product_company_id_supplier_id_fkey` — `FOREIGN KEY (company_id, supplier_id) REFERENCES supplier(company_id, id) ON DELETE RESTRICT` — родитель защищён от удаления при наличии этой ссылки.
- `supplier_product_delivery_days_check` — `CHECK (((delivery_days >= 0) AND (delivery_days <= 365)))`
- `supplier_product_min_order_check` — `CHECK ((min_order > 0))`
- `supplier_product_pkey` — `PRIMARY KEY (id)`
- `supplier_product_price_check` — `CHECK ((price >= (0)::numeric))`
- `supplier_product_version_check` — `CHECK ((version > 0))`

## Индексы

Уникальные индексы обеспечивают ограничения PK и UNIQUE. Прочие индексы поддерживают чтение каталога, очередей и временных диапазонов.

```sql
CREATE UNIQUE INDEX accounts_label_unique ON module5_lab.accounts USING btree (label)
CREATE UNIQUE INDEX accounts_pkey ON module5_lab.accounts USING btree (id)
CREATE UNIQUE INDEX flyway_schema_history_pk ON module5_lab.flyway_schema_history USING btree (installed_rank)
CREATE INDEX flyway_schema_history_s_idx ON module5_lab.flyway_schema_history USING btree (success)
CREATE UNIQUE INDEX analytics_snapshot_company_id_id_key ON public.analytics_snapshot USING btree (company_id, id)
CREATE UNIQUE INDEX analytics_snapshot_pkey ON public.analytics_snapshot USING btree (id)
CREATE UNIQUE INDEX app_user_email_key ON public.app_user USING btree (email)
CREATE UNIQUE INDEX app_user_pkey ON public.app_user USING btree (id)
CREATE UNIQUE INDEX uq_user_company_id ON public.app_user USING btree (company_id, id)
CREATE UNIQUE INDEX auth_rate_limit_pkey ON public.auth_rate_limit USING btree (bucket)
CREATE INDEX calculation_by_company ON public.calculation_job USING btree (company_id, id)
CREATE UNIQUE INDEX calculation_job_company_id_id_key ON public.calculation_job USING btree (company_id, id)
CREATE UNIQUE INDEX calculation_job_pkey ON public.calculation_job USING btree (id)
CREATE INDEX calculation_queue ON public.calculation_job USING btree (status, id)
CREATE UNIQUE INDEX calculation_request_pkey ON public.calculation_request USING btree (company_id, user_id, request_key)
CREATE UNIQUE INDEX company_pkey ON public.company USING btree (id)
CREATE UNIQUE INDEX flyway_schema_history_pk ON public.flyway_schema_history USING btree (installed_rank)
CREATE INDEX flyway_schema_history_s_idx ON public.flyway_schema_history USING btree (success)
CREATE UNIQUE INDEX import_job_company_id_user_id_request_key_key ON public.import_job USING btree (company_id, user_id, request_key)
CREATE UNIQUE INDEX import_job_pkey ON public.import_job USING btree (id)
CREATE INDEX import_job_queue ON public.import_job USING btree (status, id)
CREATE UNIQUE INDEX import_row_error_pkey ON public.import_row_error USING btree (job_id, row_number)
CREATE UNIQUE INDEX inventory_pkey ON public.inventory USING btree (product_id)
CREATE UNIQUE INDEX product_company_id_id_key ON public.product USING btree (company_id, id)
CREATE UNIQUE INDEX product_company_id_sku_key ON public.product USING btree (company_id, sku)
CREATE INDEX product_company_name ON public.product USING btree (company_id, name, id)
CREATE UNIQUE INDEX product_pkey ON public.product USING btree (id)
CREATE INDEX purchase_by_company_created ON public.purchase USING btree (company_id, created_at DESC, id)
CREATE UNIQUE INDEX purchase_company_id_id_key ON public.purchase USING btree (company_id, id)
CREATE INDEX purchase_company_status ON public.purchase USING btree (company_id, status, id)
CREATE UNIQUE INDEX purchase_pkey ON public.purchase USING btree (id)
CREATE UNIQUE INDEX purchase_item_pkey ON public.purchase_item USING btree (id)
CREATE INDEX purchase_item_product ON public.purchase_item USING btree (company_id, product_id)
CREATE UNIQUE INDEX purchase_item_purchase_id_product_id_key ON public.purchase_item USING btree (purchase_id, product_id)
CREATE UNIQUE INDEX purchase_request_pkey ON public.purchase_request USING btree (company_id, user_id, request_key)
CREATE INDEX recommendation_order ON public.recommendation USING btree (snapshot_id, priority, product_id)
CREATE UNIQUE INDEX recommendation_pkey ON public.recommendation USING btree (id)
CREATE UNIQUE INDEX recommendation_snapshot_id_product_id_key ON public.recommendation USING btree (snapshot_id, product_id)
CREATE INDEX revoked_session_expiry ON public.revoked_session USING btree (expires_at)
CREATE UNIQUE INDEX revoked_session_pkey ON public.revoked_session USING btree (sid)
CREATE INDEX sale_company_date ON public.sale USING btree (company_id, sale_date)
CREATE UNIQUE INDEX sale_company_id_product_id_sale_date_key ON public.sale USING btree (company_id, product_id, sale_date)
CREATE UNIQUE INDEX sale_pkey ON public.sale USING btree (id)
CREATE UNIQUE INDEX supplier_company_id_id_key ON public.supplier USING btree (company_id, id)
CREATE UNIQUE INDEX supplier_company_id_normalized_name_key ON public.supplier USING btree (company_id, normalized_name)
CREATE UNIQUE INDEX supplier_pkey ON public.supplier USING btree (id)
CREATE INDEX offer_by_supplier ON public.supplier_product USING btree (company_id, supplier_id, product_id)
CREATE UNIQUE INDEX supplier_product_company_id_product_id_supplier_id_key ON public.supplier_product USING btree (company_id, product_id, supplier_id)
CREATE UNIQUE INDEX supplier_product_pkey ON public.supplier_product USING btree (id)
```

## Выбор типов

BIGINT IDENTITY даёт генерируемый ключ без зависимости от внешнего артикула. Внешние ключи повторяют тип родителя. INTEGER применяется для неделимых количеств, версий и счётчиков. Для денег NUMERIC(14,2) сохраняет точные копейки при умножении и суммировании. DATE хранит календарный день продажи и границу окна аналитики. TIMESTAMP WITH TIME ZONE фиксирует абсолютный момент регистрации, публикации или приёмки. VARCHAR ограничивает артикулы, статусы и имена с верхней границей контракта. TEXT используется для JSON, диагностических данных и строк с отдельной Unicode-проверкой. UUID идентифицирует повтор операции. BYTEA сохраняет исходные байты CSV для проверки дайджеста и повторного чтения.

## Значения перечислений

| Область | Значения и смысл |
|---|---|
| Закупка | DRAFT — изменяемый черновик; CREATED — состав подтверждён; ORDERED — заказано у поставщика; RECEIVED — принято на склад; CANCELLED — отменено. |
| Задание | QUEUED — ожидает; RUNNING — выполняется; COMPLETED — завершено; FAILED — фатальная ошибка. Для импорта COMPLETED_WITH_ERRORS означает обработку файла с ошибками отдельных строк. |
| Приоритет | 0 CRITICAL — запас на срок поставки или меньше; 1 NEED_PURCHASE — достигнута точка заказа; 2 NORMAL — запас выше точки заказа; 3 NO_SALES — за окно не зарегистрированы продажи. |
| Импорт | PRODUCTS — каталог; INVENTORY — абсолютные остатки; SALES — дневные продажи; SUPPLIERS — условия поставщика. |

## Назначение индексов

| Индекс или группа | Операция |
|---|---|
| Все PK | Точечный поиск по идентификатору; контроль уникальности строки и проверка ссылки дочерней таблицы. Составные PK журналов запросов обслуживают повтор POST, а ключ import_row_error — постраничное чтение ошибок по заданию. |
| UNIQUE (company_id,id) | Проверка составных FK без смешивания организаций. |
| app_user_email_key | Поиск при входе и защита от повторной регистрации адреса. |
| accounts_label_unique | Однозначное имя учебного счёта. |
| product_company_id_sku_key | Поиск по SKU при CSV-импорте. |
| supplier_company_id_normalized_name_key | Поиск существующего поставщика по нормализованному имени при импорте. |
| supplier_product_company_id_product_id_supplier_id_key и offer_by_supplier | Два направления каталога предложений: по товару и по поставщику. |
| sale_company_id_product_id_sale_date_key, sale_company_date | Замена дневной продажи, диапазон дат для аналитики. |
| product_company_name | Выдача каталога по имени в рамках организации. |
| import_job_queue и calculation_queue | Выбор следующего ожидающего задания по статусу и id. |
| import_job_company_id_user_id_request_key_key | Повтор импорта по ключу пользователя. |
| recommendation_snapshot_id_product_id_key и recommendation_order | Поиск товара в снимке и выдача по срочности с пагинацией. |
| purchase_by_company_created и purchase_company_status | Страница закупок по времени; отбор ORDERED для подсчёта поставок. |
| purchase_item_product и purchase_item_purchase_id_product_id_key | Поиск истории товара; получение позиций заказа и запрет повторения товара. |
| revoked_session_expiry | Очистка истёкших отзывов токенов. |
| calculation_by_company | Поиск заданий организации по id. Ключ совпадает с уникальным индексом calculation_job_company_id_id_key; отдельный индекс избыточен. |
| flyway_schema_history_s_idx в обеих схемах | Служебная проверка результата миграций Flyway. |

Для NOT NULL обязательность и назначение указаны в одной строке словаря. PK определяет идентичность записи; перечисленные поля каждого UNIQUE задают бизнес-ключ. Денежные CHECK исключают отрицательные цены и неверные суммы, версии начинаются с единицы, количества отражают целые единицы, а проверка received_at связывает дату приёмки со статусом. Для составных FK обязательна совместимость всей пары, включая организацию.

## Служебная таблица Flyway

Одинаковое определение в public и module5_lab. installed_rank (integer, PK) задаёт порядок; version (varchar(50), nullable) — версию; description (varchar(200)) — описание; type (varchar(20)) — тип; script (varchar(1000)) — файл; checksum (integer, nullable) — контрольную сумму; installed_by (varchar(100)) — роль; installed_on (timestamp, default now()) — время; execution_time (integer) — длительность в мс; success (boolean) — успешность. Остальные поля обязательны.
