# Email Service

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [grpc](grpc.md) | [kafka](kafka.md)


Коротко
- Spring Boot сервис отправки писем.
- Два входа: REST (protobuf в body) и gRPC (EmailPayload2).
- REST-слой работает как stateless SSO resource server: `POST /api/email/send` и `POST /api/email/priority/send` требуют Bearer JWT от `user-service` и пропускают только `ROLE_ADMIN`/`ROLE_OWNER`.
- Через этот REST-слой `admin-panel` делает direct send и аварийный `Maintenance Mail` по текущему admin access token.
- Обычный пользовательский JWT сознательно не допускается в REST: рабочие бизнес-сценарии идут через gRPC/Kafka, а REST оставлен для админки и ручных тестов.
- gRPC путь отправляет сообщения в Kafka, REST отправляет напрямую через SMTP или публикует priority-задачу в Kafka.
- gRPC-вход сейчас считается внутренним сетевым каналом: в текущем коде и конфиге не описаны TLS/mTLS или JWT-механизмы именно для gRPC, поэтому внешним защищённым контуром остаётся REST + Bearer JWT.

Что читать дальше
- [REST API](api.md)
- [gRPC](grpc.md)
- [Kafka интеграция](kafka.md)
- [Конфигурация](config.md)

Полезные исходники
- REST controller: ../../../email-service/src/main/java/com/flexikanban/emailservice/controller/EmailController.java
- gRPC service: ../../../email-service/src/main/java/com/flexikanban/emailservice/grpc/GrpcEmailService.java
- Kafka producer: ../../../email-service/src/main/java/com/flexikanban/emailservice/kafka/EmailKafkaProducer.java
- Конфиг: ../../../email-service/src/main/resources/application.properties
