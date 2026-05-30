# Email Service - Kafka

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [grpc](grpc.md) | [kafka](kafka.md)


Назначение
- Публикует сообщения в Kafka для email-sender.

Топик
- email-priority - основной топик, куда отправляются события с письмами.

Надежность и валидация
- Перед отправкой в Kafka выполняется дополнительная валидация payload (email/to/subject/body).
- Публикация выполняется транзакционно (`KafkaTemplate.executeInTransaction(...)`).
- Включены producer-настройки надежности:
  - `acks=all`
  - `enable.idempotence=true`
  - `transaction-id-prefix`
  - retries/backoff/timeouts/batch/compression.
- Сообщение считается отправленным только после подтверждения delivery (`send(...).get(...)`).

Где смотреть
- Kafka producer: ../../../email-service/src/main/java/com/flexikanban/emailservice/kafka/EmailKafkaProducer.java
- Validator: ../../../email-service/src/main/java/com/flexikanban/emailservice/service/EmailRequestValidator.java
- Конфиг Kafka: ../../../email-service/src/main/resources/application.properties
