# Email Service - REST API

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [grpc](grpc.md) | [kafka](kafka.md)

Авторизация
- `POST /api/email/**` требует Bearer JWT от `user-service`.
- Проверяются подпись RS256, `iss`, `aud`, JWKS и admin-role в `roles` claim.
- В REST пропускаются только `ROLE_ADMIN` и `ROLE_OWNER`.
- REST-слой stateless: cookie/session auth не используется.
- Без валидного Bearer REST-ручки возвращают `401`.
- С валидным, но обычным пользовательским JWT REST-ручки возвращают `403`.
- `swagger-ui`, `v3/api-docs` и `actuator` остаются открытыми.

POST /api/email/send
- Body: protobuf EmailPayload (binary).
- Отправляет письмо напрямую через JavaMailSender.
- Предназначен для ручных тестов и админских служебных сценариев, а не для обычного пользовательского трафика.
- Ответ: `200 OK` при успехе, `400/401/403` при ошибке разбора или авторизации.

POST /api/email/priority/send
- Body: JSON `{to, subject, body}`.
- Публикует приоритетную отправку в Kafka.
- Используется `admin-panel` для direct email и сценария `Maintenance Mail`.
- Обычные пользовательские access token сюда не допускаются.
- Ответ: `200 OK` при постановке в очередь, `400/401/403/502` при ошибке.

Где смотреть
- Контроллер: ../../../email-service/src/main/java/com/flexikanban/emailservice/controller/EmailController.java
- HELP.md с примером: ../../../email-service/HELP.md
