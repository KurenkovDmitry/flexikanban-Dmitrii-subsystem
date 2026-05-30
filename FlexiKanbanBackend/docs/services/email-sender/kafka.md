# Email Sender - Kafka

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Sender](README.md)
- Разделы: [config](config.md) | [kafka](kafka.md) | [smtp](smtp.md)


Поддерживаемые топики
- email-priority - JSON сообщения с полями to/subject/body.
- email-proto - Protobuf сообщения EmailPayload2.

Поведение
- Manual ack (ack-mode: manual).
- Консьюмеры разделены по топикам и имеют отдельные настройки:
  - отдельные group id (`priority-group-id`, `proto-group-id`),
  - отдельная concurrency (`priority-concurrency`, `proto-concurrency`),
  - отдельные executors для listener-thread pools.
- Чтение настроено как `read_committed`.
- SMTP аккаунт выбирается по source topic (а не через round-robin):
  - `email-priority` -> `priority-index`,
  - `email-proto` -> `proto-index`.
- В случае сбоя primary sender используется fallback sender (если доступен).

Где смотреть
- Консьюмер: ../../../email-sender/src/main/java/com/flexikanban/emailsender/EmailKafkaConsumer.java
- Конфиг Kafka: ../../../email-sender/src/main/resources/application.yml
- Topic-based routing: ../../../email-sender/src/main/java/com/flexikanban/emailsender/service/EmailService.java
