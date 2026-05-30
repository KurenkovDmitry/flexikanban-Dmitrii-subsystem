# Потоки данных

Навигация
- [Общая документация](../README.md)
- [Архитектура](README.md)
- Разделы: [инфраструктура](infrastructure.md) | [потоки](flows.md)
- [Микросервисы](../services/README.md)
- [Операции](../operations/README.md)
- [Диаграммы](../diagrams/c4/flexikanban)


User sync
- User Service пишет события пользователя в Kafka (user-sync-topic).
- Project Service читает события и обновляет локальную таблицу users.
- Project Service отправляет ack обратно в Kafka.
- Chat Service также читает `user-sync`, обновляет локальную таблицу `user_profile_by_id` и отправляет ack обратно в Kafka.
- При старте Chat Service дополнительно делает bootstrap full sync профилей из user-service по gRPC, чтобы не ждать новых событий после деплоя.
- После обновления профиля Chat Service может разослать `user.profile.updated` в активные WS комнаты, где присутствует пользователь.

Email
- Email Service принимает gRPC запросы и публикует события в Kafka (email-priority).
- Email Sender читает Kafka и отправляет письма через SMTP.
- Email Service также поддерживает REST‑endpoint для прямой отправки через SMTP.

Chat
- Chat Service публикует события в Kafka (chat-events).
- Подписчик в других сервисах может сохранять события (например, project-service-main).

Moderation pipeline + safe mode
- `project-service` публикует задания в `moderation-project-jobs`, `chat-service` — в `moderation-chat-jobs`.
- `moderation-service` (несколько реплик) читает оба потока, применяет модерацию и публикует результаты в `moderation-project-results` и `moderation-chat-results`.
- `project-service` применяет результаты к полям `*_moderated` (проекты/задачи).
- `chat-service` применяет результаты к сообщениям (`content_moderated`, `moderation_status`).
- В `safe mode` клиент получает именно moderated-поля; для чатов сервис ждёт модерацию ограниченное время и возвращает notice при таймауте.
- Есть ежедневный `end_of_day` пересмотр: в заданное время модератор повторно проверяет сохранённые поля, если изменилась версия лексикона.

Notifications
- Notification Service по расписанию читает кандидатов из `project-service` через internal server-streaming gRPC.
- `project-service` отдаёт кандидатов батчами, отсортированными по пользователю, чтобы downstream не держал весь snapshot в памяти.
- Отдельного runtime-вызова `notification-service -> user-service` для technical opt-in больше нет: `project-service` фильтрует кандидатов по локально синхронизированным user-sync полям `enabled`, `locked`, `technical_newsletter_subscribed`.
- Notification Service сейчас использует только Email-канал и публикует письма в Kafka/Schema Registry.

Источники
- user-service/outbox + kafka: ../../user-service/src/main/java/com/flexikanban/userservice/outbox
- project-service user sync: ../services/project-service/user-sync.md
- chat-service user sync: ../../chat-service/internal/usersync
- email-service kafka: ../services/email-service/kafka.md
- email-sender kafka: ../services/email-sender/kafka.md
- chat-service README: ../../chat-service/README.md
- moderation-service pipeline: ../services/moderation-service/pipeline.md
- notification-service main: ../../notification-service/src/main.py
