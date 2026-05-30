# User Service - Outbox и Kafka sync

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [data](data.md) | [outbox](outbox.md)

Назначение
- Надёжная доставка изменений пользователя через Kafka (паттерн outbox).
- Отправка событий в `project-service` и другие подписчики без прямых синхронных вызовов.

Как работает
- `OutboxService.saveEvent(...)` теперь работает только внутри внешней бизнес-транзакции и fail-fast роняет операцию, если запись outbox не сохранилась.
- Изменение пользователя создаёт типизированную запись outbox с `aggregate_type=USER`, `aggregate_id`, enum `type`, статусом `PENDING`, счётчиком `retries >= 0` и таймстампами `created_at/updated_at`.
- `OutboxProcessor` с конфигурируемыми `app.outbox.processor.fixed-delay-ms` и `app.outbox.processor.batch-size` берёт пачку `PENDING`, но перед publish не доверяет уже прочитанной сущности вслепую: запись сначала "захватывается" compare-and-set переходом `PENDING -> PROCESSING`.
- У `OutboxProcessor` больше нет общей длинной DB-транзакции на весь batch: чтение и обновление статусов идут отдельными repository-вызовами, а сам publish теперь запускается на выделенном async executor-е, чтобы scheduler не ждал Kafka broker в своём потоке.
- Если тот же event параллельно увидел другой инстанс, только один из них сможет реально перевести запись в `PROCESSING`; второй пропустит событие и не сделает двойной publish.
- После broker ack и успешного завершения producer transaction запись переводится в `SENT`: это означает, что Kafka уже приняла сообщение, но downstream ack от внешнего сервиса ещё не пришёл.
- Если payload битый или локальная отправка падает до Kafka callback, событие переводится в `FAILED`, `retries` увеличивается, а обработка пачки продолжается дальше.
- Async callback больше не опирается на JPA entity из scheduler-потока: статус меняется через compare-and-set repository update по `eventId`, чтобы не ловить detached entity и не перетирать запись наивным `save(...)`.
- `KafkaResponseConsumer` принимает protobuf `Ack`, валидирует `payload`, `eventId` и enum `status`, затем:
  - удаляет событие при `ACK_STATUS_SUCCESS`, только если локальная запись всё ещё в статусе `SENT`;
  - переводит событие в `FAILED` при первом `ACK_STATUS_FAILED`, только если локальная запись была `SENT`; при этом `retries` увеличивается ещё на единицу, потому что end-to-end доставка завершилась неуспешно;
  - игнорирует дублирующий `FAILED`, чтобы не запускать повторный инцидентный шум;
  - игнорирует неожиданные ack для `PENDING`/`PROCESSING`, чтобы внешний шум или переупорядочивание сообщений не ломали локальный state machine;
  - подтверждает и пропускает невосстановимо плохие ack (`битый protobuf`, нечисловой `eventId`, `ACK_STATUS_UNSPECIFIED`/`UNRECOGNIZED`), чтобы consumer не зациклился.
- Поздний `SUCCESS` для уже `FAILED` записи сейчас только логируется и не затирает инцидент.

Что хранится в записи outbox
- `aggregate_type` - тип агрегата; сейчас фактически только `USER`.
- `aggregate_id` - идентификатор пользователя.
- `type` - enum события (`CREATED`, `UPDATED`, `DELETED`).
- `payload_after` и `payload_before` - Base64 protobuf-снимки пользователя.
- `status`, `retries`, `created_at`, `updated_at` - состояние доставки и техническая диагностика.

Статусы outbox
- `PENDING` - событие сохранено в БД и ждёт отправки.
- `PROCESSING` - событие взято текущим воркером на отправку.
- `SENT` - Kafka broker уже подтвердил publish, ждём downstream ack.
- `FAILED` - отправка или downstream-обработка завершилась неуспешно.

Kafka topics
- `user-sync-topic` - публикация изменений пользователя.
- `user-sync-response-topic` - ack об обработке.

Что важно про текущий контракт
- Поле `Ack.status` в protobuf теперь является общим enum `AckStatus` с кодами `ACK_STATUS_SUCCESS` и `ACK_STATUS_FAILED`.
- `project-service` и `chat-service` уже переведены на тот же enum и публикуют ack асинхронно: handler только ставит ack в локальную очередь, а отдельный worker ждёт broker ack и логирует ошибку callback-ом.
- `saveEvent(...)` теперь жёстко валидирует форму payload под тип события: `CREATED` требует только `payload_after`, `UPDATED` требует и `payload_before`, и `payload_after`, `DELETED` требует только `payload_before`.
- Rollback `UPDATED` больше не делает опасный `save(detachedEntity)`: код сначала загружает текущего пользователя и только потом накатывает частичный snapshot.
- Автоматическая компенсация больше убрана из обычного publish/ack flow: failed delivery теперь фиксируется как `FAILED`-инцидент, а не пытается молча откатить локальные данные по неполному snapshot.
- `rollbackAggregate(...)` оставлен только как ручной аварийный инструмент; `DELETE` компенсация сознательно не восстанавливает пользователя «из воздуха», потому что snapshot не содержит `DataSecret`, `recent_messages`, согласие на маркетинговую рассылку и другие локальные детали.
- Переходы статусов теперь делаются через compare-and-set repository update-ы, а не через наивное `save(...)` уже прочитанной сущности. Это не заменяет `SKIP LOCKED`, но убирает самый опасный сценарий двойной отправки одного `PENDING` event.
- Async publish в `KafkaPublisher` не делает `SENT` “раньше времени”: worker thread всё ещё ждёт broker ack и завершения Kafka transaction, а уже потом вызывает success-callback `OutboxProcessor`.
- Publish/ack теперь пишут Micrometer-метрики `flexikanban_user_service_kafka_publish_*` и `flexikanban_user_service_kafka_ack_*`.

Что осознанно не менялось
- Kafka key пока не переведён на `aggregateId`, чтобы не менять partitioning существующего topic без отдельного rollout-а.
- В `OutboxProcessor` всё ещё нет `SKIP LOCKED`, watchdog-а по `PROCESSING` и бизнес-retry/backoff; compare-and-set уже уменьшает гонки, но не делает multi-instance схему полностью зрелой.
- FAILED запись теперь остаётся операционным инцидентом до отдельного retry/DLQ/manual-recovery rollout; это намеренно лучше, чем скрытая автокомпенсация по неполному snapshot.

Где смотреть
- OutboxProcessor: ../../../user-service/src/main/java/com/flexikanban/userservice/outbox/OutboxProcessor.java
- OutboxService/Repository: ../../../user-service/src/main/java/com/flexikanban/userservice/outbox
- KafkaPublisher: ../../../user-service/src/main/java/com/flexikanban/userservice/kafka/KafkaPublisher.java
- KafkaResponseConsumer: ../../../user-service/src/main/java/com/flexikanban/userservice/kafka/KafkaResponseConsumer.java
