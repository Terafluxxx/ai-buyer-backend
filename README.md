# AI Buyer Backend

Java 21 / Spring Boot 3.5.7 / PostgreSQL / Maven. Модульный монолит.

## Реализовано

- Расчётное ядро рекомендаций по разделу 5 API.
- `POST /api/v1/auth/register`: атомарное создание компании и пользователя.
- `POST /api/v1/auth/login`: BCrypt, JWT HS256 на 3600 секунд.
- `GET /api/v1/auth/me`, `GET /api/v1/companies/current`.
- `POST /api/v1/auth/logout`: постоянный отзыв текущей сессии в БД.
- Flyway, единые ошибки, строгие JSON-поля, лимит попыток на IP в БД.
- Каталог товаров, остатки, дневные продажи и сводка продаж.
- Поставщики и предложения. Зарегистрируйте поставщика через `POST /api/v1/suppliers`, затем создайте предложение через `PUT /api/v1/suppliers/{supplierId}/products/{productId}`. Пример тела для нового предложения:

  ```json
  {"price":"1250.00","deliveryDays":7,"minOrder":5,"version":0}
  ```

  Предложения товара доступны через `GET /api/v1/products/{productId}/suppliers`. Для выбора передайте ID поставщика и текущую версию в `PATCH /api/v1/products/{productId}`.

## CSV-импорт

`POST /api/v1/imports` принимает multipart-поля `type` и `file`, Bearer-токен и UUID в заголовке `Idempotency-Key`. Допустим CSV в UTF-8 размером до 10 MiB и до 10 000 строк данных.

| type | Заголовки |
|---|---|
| PRODUCTS | sku,name и необязательный category |
| INVENTORY | sku,quantity |
| SALES | sku,sale_date,quantity |
| SUPPLIERS | supplier_name,sku,price,delivery_days,min_order |

Ответ 202 содержит ID задания и заголовок Location. По этому адресу доступны статус и счётчики, по `/api/v1/imports/{id}/errors` — ошибки строк. Исходные байты, счётчики и позиция обработки хранятся в PostgreSQL. После перезапуска обработчик продолжает с последней подтверждённой строки. Продажи и остатки загружаются абсолютными значениями.

## Серверная аналитика

`GET /api/v1/analytics/policy` возвращает параметры расчёта. Для ручного запуска отправьте пустой `POST /api/v1/analytics/recalculations` с UUID в `Idempotency-Key`. Ответ 202 содержит адрес задания в `Location`. После изменения данных и при смене дня UTC сервер также планирует пересчёт автоматически.

`GET /api/v1/recommendations` возвращает позиции к закупке. Передайте `onlyPurchasable=false` для всех товаров и `snapshotId` для следующих страниц одного расчёта. `GET /api/v1/dashboard` возвращает бюджет, число рекомендаций без цены, потенциальные дефициты и первые десять позиций. До первого снимка оба запроса возвращают 409 ANALYTICS_NOT_READY.

## Закупки

`POST /api/v1/purchases` создаёт черновик. Передайте UUID в заголовке `Idempotency-Key`, идентификатор поставщика и от 1 до 100 позиций. Для закупки по рекомендации укажите в позиции `recommendationId` из последнего актуального снимка.

```json
{"supplierId":"4","items":[{"productId":"12","quantity":20,"recommendationId":"53"}]}
```

`GET /api/v1/purchases` возвращает список, `GET /api/v1/purchases/{id}` — карточку с ценами, зафиксированными в позициях. Состав черновика можно заменить через `PUT /api/v1/purchases/{id}` с текущей версией.

Для учебной организации с записью в `purchase_route` переход в CREATED назначает руководителя. Его решение через `PATCH /api/v1/purchases/{id}/approval` обязательно до ORDERED. Роль запрашивается через `GET /api/v1/purchase-routes/current`. Событие записывается в одной транзакции с изменением. После доставки на внутренний обработчик оно видно в `GET /api/v1/notifications`. Включение демоданных требует DEMO_PURCHASES=true и DEMO_PASSWORD при запуске отдельной демобазы. В обычной сборке они отключены.

Через `PATCH /api/v1/purchases/{id}/status` передаются `status` и `version`. Обычный цикл — DRAFT → CREATED → ORDERED → RECEIVED. Отмена доступна до приёмки. Подтверждённые заказы уменьшают рекомендуемое количество. Приёмка увеличивает остатки всех позиций одной транзакцией. Повтор запроса со старой версией возвращает 409.

## Запуск

Создайте `.env` (не коммитить):

```dotenv
DATABASE_PASSWORD=<случайный-пароль>
JWT_SECRET=<base64-от-32-случайных-байт>
```

JWT_SECRET можно получить командой `openssl rand -base64 32`.

```sh
docker compose up --build
```

API: `http://localhost:8080/api/v1`. PostgreSQL хранится в постоянном volume.
Production требует TLS на reverse proxy. Все инстансы должны использовать одну БД и один JWT_SECRET.
Лимит входа: AUTH_ATTEMPT_LIMIT=20 за AUTH_WINDOW_SECONDS=60 секунд на реальный IP соединения.
Заголовки X-Forwarded-For не доверяются: за прокси IP общий; настройте лимиты с учётом развёртывания.

## Проверка

```sh
mvn verify
```

Интеграционные HTTP-тесты используют H2 в PostgreSQL mode. Они не заменяют проверку на настоящем PostgreSQL.
Профиль `local-jre-check` позволяет компилировать ECJ и выполнять тесты на Java 17 в ограниченной среде;
целевая сборка и CI используют Java 21.

## GitHub Flow

Ветка от main → небольшие коммиты → PR → зелёные проверки → review → merge.
Никакие реальные даты коммитов и PR не изменяются.

## Практическая работа №5

[Миграции, словарь данных, транзакции и восстановление PostgreSQL](docs/module5/README.md).
