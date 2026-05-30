# Email Service - gRPC

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [grpc](grpc.md) | [kafka](kafka.md)


Назначение
- Принимает запросы EmailPayload2 и публикует их в Kafka.
- Используется для асинхронной отправки через email-sender.
- Контракт ответа `SendEmailResponse` содержит `success` и `message`; `user-service` теперь проверяет не только факт успешного RPC, но и этот прикладной флаг.
- Текущий gRPC-вход остаётся внутренним plaintext-контуром: TLS/mTLS/JWT для gRPC здесь пока не описаны, поэтому transport security на клиентах нужно включать только после согласованного rollout обеих сторон.

Где смотреть
- gRPC сервис: ../../../email-service/src/main/java/com/flexikanban/emailservice/grpc/GrpcEmailService.java
- Proto: ../../../email-service/src/main/proto/email.proto
- Конфиг: ../../../email-service/src/main/resources/application.properties
