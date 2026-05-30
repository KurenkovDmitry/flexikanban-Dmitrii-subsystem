# Notification Service

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Notification Service](README.md)
- Разделы: [config](config.md) | [flow](flow.md) | [templates](templates.md)


Коротко
- Python сервис плановой рассылки уведомлений.
- Сейчас работает только канал Email (остальные каналы убраны до будущего расширения).
- Получает кандидатов уведомлений через internal gRPC stream из `project-service`.
- Для больших выборок читает кандидатов батчами и не держит весь snapshot в памяти.
- Технический opt-in из `user-service` влияет только на email-канал: `project-service` больше не отбрасывает из потока in-app кандидатов, но не пробрасывает email downstream, если в sync-профиле выключен `technical_newsletter_subscribed`.
- Публикует email-события в Kafka `email-proto` через Schema Registry (Protobuf `EmailPayload2`).
- Поддерживает иерархические пользовательские настройки: project -> board -> column -> task.
- Поддерживает управляемую сетку delivery-slots и user notices при изменениях сетки.
- Имеет admin endpoint массовой email-рассылки (`/api/notifications/admin/marketing/send`).
- Учитывает глобальный opt-in: если нет согласия (`consent_granted=false`) или выключен email, уведомления не отправляются.
- User-facing REST endpoint-ы настроек и notices требуют Bearer access token `user-service` и разрешают доступ только к своему `user_id`.

Авторизация API
- `GET/PUT/DELETE /api/notifications/settings/*` и `GET/POST /api/notifications/notices/*` требуют `Authorization: Bearer <access_token>` от `user-service`.
- User-facing endpoint-ы принимают запрос только от владельца токена: `user_id` в URL/body должен совпадать с пользователем из `user-service /api/users/profile/me`.
- `POST /api/notifications/dispatch/run` больше не публичный: требует Bearer token пользователя с ролью `ROLE_ADMIN` или `ROLE_OWNER`.
- `/api/notifications/admin/*` по-прежнему обслуживает только админка через `X-Admin-Token` и подписанные `X-Admin-Panel-*`.

Тесты
- Для сервиса добавлен unit-набор на `unittest`:
  - `notification-service/tests/test_config.py`
  - `notification-service/tests/test_models.py`
  - `notification-service/tests/test_template_renderer.py`
  - `notification-service/tests/test_scheduler_helpers.py`
- Локальный запуск:
  - `cd notification-service && python3 -m unittest discover -s tests -p 'test_*.py' -v`
- CI-обертка с markdown-отчетом:
  - `bash scripts/ci/run-notification-service-tests.sh`

Что читать дальше
- [Конфигурация](config.md)
- [Поток выполнения](flow.md)
- [Шаблоны](templates.md)

Полезные исходники
- Точка входа: ../../../notification-service/src/main.py
- Планировщик: ../../../notification-service/src/scheduler.py
- gRPC client project-service: ../../../notification-service/src/project_client.py
- Proto контракта кандидатов: ../../../project-service-main/proto/notification/v1/notification.proto
- API настроек: ../../../notification-service/src/api.py
- Хранилище настроек: ../../../notification-service/src/database.py
- Шаблоны письма: ../../../notification-service/configs/email
