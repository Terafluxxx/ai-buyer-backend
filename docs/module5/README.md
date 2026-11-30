# Практическая работа №5. База данных AI Buyer

Отчёт для сдачи — [report.pdf](report.pdf). Словарь с типами, ключами, ограничениями и назначением полей — [data-dictionary.md](data-dictionary.md). Актуальная физическая модель — [er_diagram.puml](../data/er_diagram.puml).

## Основание и изменения модели

Исходная ER-диаграмма практической работы №2 опубликована организацией в PNG. Решение о PostgreSQL зафиксировано в архитектурном ADR. По этим материалам и действующим V1–V7 составлена физическая модель. Отдельные исходные файлы er_diagram.puml и 001_database_choice в проверенной версии репозитория документации отсутствуют.

- [Исходная ER-диаграмма](https://github.com/Terafluxxx/.github/blob/4c187f94be380af836aad2a5a587664fde15b750/docs/data/er_diagram.png)
- [Архитектурное решение](https://github.com/Terafluxxx/.github/blob/4c187f94be380af836aad2a5a587664fde15b750/docs/adr/001_architecture_style.md)

| Область исходной модели | Реализация и правило целостности |
|---|---|
| Организация и пользователь | company и app_user. V8 ограничивает автора закупки и заданий пределами одной организации. |
| Товары, остатки и продажи | product, inventory, sale. SKU уникален внутри организации. Остаток один на товар. Дневная продажа уникальна по организации, товару и дате. |
| Поставщики | supplier и supplier_product. Составной FK выбранного поставщика указывает на существующее предложение именно этого товара. |
| Рекомендации | analytics_snapshot и recommendation сохраняют неизменяемые результаты по ревизии и дате. Идентификатор товара в исторической рекомендации сохраняется и после удаления товара. |
| Закупки и позиции | purchase и purchase_item. Цена, срок, минимальная партия и сумма строки фиксируются в позиции. CHECK проверяет сумму, количество и условия приёмки. |
| Эксплуатационные данные | Таблицы заданий, ошибок, запросов и отзыва сессий поддерживают повторяемость POST, возобновление обработки и контроль доступа. |

## Миграции и воспроизводимость

Рабочая цепочка находится в src/main/resources/db/migration. Приложение запускает её через Flyway при старте. V8 добавляет четыре составных FK авторства, родительский UNIQUE и индекс списка закупок. Уже применённые V1–V7 сохранены. В базе с нарушениями FK PostgreSQL отменит V8. Перед повтором следует сопоставить владельцев с источником данных, исправить расхождения в отдельной транзакции и повторить migrate. Решение по инструменту зафиксировано в [ADR](../adr/002_migration_tool.md).

В отдельной схеме module5_lab учебная цепочка в migrations показывает три стадии: V001 создаёт accounts, V002 добавляет ограничения, V003 загружает два демонстрационных счёта. Для повторения нужны PostgreSQL 17, Flyway CLI с поддержкой PostgreSQL, psql и Python 3. Команды выполняются из корня репозитория против одноразовой базы. FLYWAY_URL задаёт JDBC URL, FLYWAY_USER и FLYWAY_PASSWORD — тестовую роль. Для psql укажите те же параметры через PGHOST/PGPORT/PGDATABASE/PGUSER и PGPASSFILE.

```sh
flyway -locations=filesystem:src/main/resources/db/migration -target=7 migrate
flyway -locations=filesystem:src/main/resources/db/migration migrate
flyway -locations=filesystem:src/main/resources/db/migration validate
flyway -locations=filesystem:src/main/resources/db/migration migrate
flyway -configFiles=module5-flyway.conf migrate
flyway -configFiles=module5-flyway.conf validate
python3 docs/module5/transactions_demo/verify.py
```

Контрольный прогон включал обновление V7→V8, повторный запуск, установку в новую БД и побайтовое сравнение schema-only дампов (один ключ pg_dump --restrict-key, одинаковые флаги). Повторный migrate применил ноль версий. В журнале Flyway значение target=null у повторного запуска означает отсутствие новой целевой версии.

## Индексы под запросы приложения

| Запрос | Индекс | Для чего |
|---|---|---|
| Список закупок компании по дате убывания, затем id ASC | purchase_by_company_created(company_id,created_at DESC,id ASC), V8 | Позволяет получить страницу в требуемом порядке без отдельной сортировки при выборе этого пути планировщиком. |
| Продажи компании за период | sale_company_date(company_id,sale_date), V2 | Равенство по компании и диапазон дат ограничивают читаемые продажи. |
| Страница рекомендаций снимка | recommendation_order(snapshot_id,priority,product_id), V6 | Фильтр снимка и порядок приоритета совпадают с порядком ключей индекса. |
| Позиции заказа по товару | purchase_item_product(company_id,product_id), V7 | Поддерживает проверку использования товара. |

На малой таблице последовательное чтение может быть дешевле. Дополнительные индексы занимают место и увеличивают стоимость записи.

## Проверки и эксплуатация

- [Транзакции и два параллельных соединения](transactions_demo/README.md)
- [Регламент резервного копирования](backup_instructions.md)
- [Протокол восстановления](backup_check.md)
- [Вывод миграций](evidence/migrations.txt), [вывод транзакций](evidence/transactions.txt), [вывод восстановления](evidence/restore.txt)

В отдельной тестовой транзакции добавлены 10 000 закупок одной организации и выполнен ANALYZE. Для первой страницы из 20 строк PostgreSQL выбрал Index Scan по purchase_by_company_created. Дополнительная сортировка в плане отсутствует. Данные опыта отменены через ROLLBACK. [SQL опыта](transactions_demo/index_plan.sql) · [Фактический план](evidence/index.txt).
