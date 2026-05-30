# Email Sender

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Sender](README.md)
- Разделы: [config](config.md) | [kafka](kafka.md) | [smtp](smtp.md)


Коротко
- Spring Boot сервис-воркер, который читает Kafka и отправляет письма.
- Поддерживает JSON и Protobuf сообщения.
- Основная работа идёт через Kafka consumer'ы и SMTP routing.
- Для HTTP-слоя использует тот же SSO JWT resource-server контур от `user-service`; открытым остаётся только `actuator`.
- Собственных бизнесовых REST endpoint'ов сейчас нет: SSO-конфигурация закрывает случайную/будущую HTTP-поверхность сервиса.
- Использует SMTP аккаунты из переменных окружения.

Что читать дальше
- [Конфигурация](config.md)
- [Kafka обработчики](kafka.md)
- [SMTP отправка](smtp.md)

Полезные исходники
- Kafka consumer: ../../../email-sender/src/main/java/com/flexikanban/emailsender/EmailKafkaConsumer.java
- Email service: ../../../email-sender/src/main/java/com/flexikanban/emailsender/service/EmailService.java
- Конфиг: ../../../email-sender/src/main/resources/application.yml
