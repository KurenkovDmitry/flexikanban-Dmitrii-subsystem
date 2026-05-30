# Notification Service - поток выполнения

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Notification Service](README.md)
- Разделы: [config](config.md) | [flow](flow.md) | [templates](templates.md)


Основной цикл
- Загружает конфигурацию и зависимости.
- На старте создаёт/обновляет таблицы: `notification_delivery_slots`, `notification_user_settings`, `notification_scope_preferences`, `notification_delivery_log`, `notification_user_notices`.
- Инициализирует базовую сетку слотов из `NOTIFICATION_DELIVERY_SLOTS`.
- Запускает планировщик по сетке `NOTIFICATION_SCAN_INTERVAL_MINUTES`.
- На каждом тике открывает internal gRPC stream `notification.v1.NotificationCandidatesService/StreamCandidates` в `project-service`.
- Передаёт `window_hours`, `past_hours` и желаемый `batch_size`, а также internal metadata `x-internal-token`.
- `project-service` сам фильтрует поток по локальной проекции `users`, которая синхронизируется из `user-service`; в выборку попадают только `enabled = true`, `locked = false`. Email адрес пробрасывается downstream только если в sync-профиле включен `technical_newsletter_subscribed`, поэтому in-app notice может появиться без разрешения на email, а письмо уйдет только при наличии обоих opt-in.
- Получает поток `NotificationCandidatesBatch`, уже отсортированный по `user_id`, `due_at`, `task_id`.
- Обрабатывает кандидатов инкрементально: держит в памяти только текущего пользователя, а не весь snapshot.
- Для каждого пользователя проверяет:
  - глобальные флаги `email_enabled` и `consent_granted`;
  - effective override по цепочке `project -> board -> column -> task`;
  - попадание в пользовательский delivery-slot (hour/minute в timezone пользователя);
  - наступление времени уведомления с учетом `notify_before`.
- Рендерит email по Jinja2-шаблонам из файлов.
- Публикует `EmailPayload2` в Kafka с сериализацией через Schema Registry.
- Фиксирует отправку в `notification_delivery_log`, чтобы не слать дубликаты в одном slot-bucket.
- При изменении/удалении слота формирует user notice (виден фронту до подтверждения `ack`).
- Admin API может выполнить массовую отправку маркетинговых email через Kafka (`/api/notifications/admin/marketing/send`).

REST auth flow
- User-facing endpoint-ы перед чтением/изменением настроек идут в `user-service /api/users/profile/me` с Bearer token и получают текущий профиль.
- `notification-service` использует ответ `profile/me` как источник `id`, `roles`, `enable`, `locked`.
- Если `user_id` из маршрута или body не совпадает с `id` профиля, сервис возвращает `403`.
- `POST /api/notifications/dispatch/run` требует Bearer token с ролью `ROLE_ADMIN` или `ROLE_OWNER`; обычный пользователь этот запуск вызвать не может.

Где смотреть
- main.py (планировщик): ../../../notification-service/src/main.py
- Scheduler: ../../../notification-service/src/scheduler.py
- Project client: ../../../notification-service/src/project_client.py
- gRPC proto: ../../../project-service-main/proto/notification/v1/notification.proto
- Email publisher (Kafka + SR): ../../../notification-service/src/email_publisher.py
