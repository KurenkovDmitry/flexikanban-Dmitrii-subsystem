# Project Service (project-service-main)

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [архитектура](architecture.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)


Коротко
- Сервис проектов: CRUD проектов, порядок, файлы.
- Доски/листы проекта: создание, стили, файлы, шаблоны.
- Колонки: создание, стили, лимиты, шаблоны, порядок, роли видимости.
- Задачи: создание, поиск (level/deep) с ранжированием, опечатками и ошибочной раскладкой, перемещение, файлы, статусы, зависимости и под‑проекты.
- Deep-search и server-side чтение по подпроектам теперь пропускают недоступные вложенные ветки вместо падения по `not found/internal error`, поэтому глобальный поиск работает по тем доскам и вложениям, к которым у пользователя реально есть доступ.
- Для `UpdateTask` внутренние 500 теперь логируются с исходной причиной и stage-context (`persist task update`, `reload task after update`, `apply auto-done...`), хотя HTTP-ответ наружу по-прежнему остаётся generic internal error.
- Архитектурные сущности: слои, архитектурные записи по задачам, seed-слои включая `DWH` и рекомендации шаблонов.
- `feature_store`: серверный read-model производных признаков проекта для рекомендаций и дальнейшей аналитики; хранит не сырые Kafka-события, а вычисленные сигналы.
- Рекомендации шаблонов: для проектов, досок и колонок на основе архитектуры, `feature_store`, типа доски и текстовых сигналов.
- Draft recommendation endpoints есть для проекта, доски и колонки: рекомендации можно получать до сохранения сущности, без обязательного `project_id/boardID/columnID` создаваемого объекта.
- Шаблоны проектов, досок и колонок теперь сохраняют и разворачивают вложенную структуру: `boards[].columns[].tasks`, `columns[].tasks`, `tasks` и `group_key`.
- Стандартные seed/recommended шаблоны обновлены до nested-формата, поэтому recommendation flow возвращает не только плоские заготовки.
- Глобальные стандартные шаблоны FlexiKanban: backend seed для проектов, досок и колонок, доступны всем пользователям через `who_can_use = NULL`.
- DWH server-side слой: аналитический профиль проекта, quality hints и идемпотентный bootstrap workflow через доски и колонки.
- Аватары проектов: загрузка/получение/удаление.
- Приглашения пользователей в проекты по email + подтверждение доступа.
- Один invite теперь может сразу выдавать доступ к root-проекту и выбранным или всем вложенным подпроектам; подтверждение по одному token активирует весь сохранённый scope.
- WS события по проектам/доскам + выдача краткоживущих токенов.
- Ленивое создание и хранение связей чатов с проектами/досками/задачами по первому `GET /projects/{id}/chats`, затем выдача chat-token для chat-service.
- Direct user chats внутри проекта: поиск собеседника среди всех участников проекта, детерминированный `chat_id`, self-invite link/QR и resolve invite на бэке.
- Global direct user chats: server-side список recent DM через `GET /chats/user/recent`, работающий по обычному Bearer access token, без `chat token` и без зависимости от `localStorage`.
- Асинхронная модерация полей проектов и задач через Kafka (`*_moderated` поля в БД).
- Safe mode: при включении у пользователя сервис отдаёт moderated-значения вместо оригинальных.
- Проекты возвращают статистику просрочек и срочных задач (с учётом подпроектов).
- Для project-service добавлен отдельный Redis-кэш проектов и batch-загрузка подпроектов для тяжёлых read-сценариев.
- Поток кандидатов для `notification-service` уже фильтруется внутри `project-service` по локально синхронизированным user-флагам `enabled`, `locked`, `technical_newsletter_subscribed`, без отдельного runtime-запроса в `user-service`.
- Авторизация интегрирована по SSO: Bearer JWT от user-service (RS256 + issuer/audience + JWKS).
- `X-User-Id` разрешён только для доверенных внутренних вызовов c `X-Internal-Token`.
- Основной интерфейс - HTTP REST + Swagger.
- Хранение: PostgreSQL + локальное файловое хранилище.
- User Sync опционален: Kafka, mock‑режим или полное отключение.
- Chat Sync опционален: Kafka, mock‑режим или полное отключение.

Что читать дальше
- [Техническая часть](technical.md)
- [Бизнесовая часть](business.md)
- [HTTP API и форматы](api.md)
- [Данные и таблицы](data.md)
- [Архитектурные сущности и roadmap](architecture.md)
- [User Sync и автономный запуск](user-sync.md)
- [Chat Sync и автономный запуск](chat-sync.md)
- [Файловое хранилище](storage.md)

Полезные исходники
- Основной запуск: ../../../project-service-main/cmd/project-service/main.go
- HTTP handlers: ../../../project-service-main/internal/adapters/http/handlers.go
- Use case: ../../../project-service-main/internal/app/project_usecase.go
- Boards use case: ../../../project-service-main/internal/app/board_usecase.go
- Columns use case: ../../../project-service-main/internal/app/column_usecase.go
- Tasks use case: ../../../project-service-main/internal/app/task_usecase.go
- User chats use case: ../../../project-service-main/internal/app/user_chat_usecase.go
- Global user chats use case: ../../../project-service-main/internal/app/global_user_chat_usecase.go
- Architecture use case: ../../../project-service-main/internal/app/architecture_usecase.go
- Feature store read model: ../../../project-service-main/internal/adapters/db/feature_store_repository.go
- DWH use case: ../../../project-service-main/internal/app/dwh_usecase.go
- Board template recommendations: ../../../project-service-main/internal/app/board_template_recommendations.go
- Column template recommendations: ../../../project-service-main/internal/app/column_template_recommendations.go
- Репозиторий Postgres: ../../../project-service-main/internal/adapters/db/project_repository.go
- Репозиторий досок: ../../../project-service-main/internal/adapters/db/board_repository.go
- Репозиторий колонок: ../../../project-service-main/internal/adapters/db/column_repository.go
- Репозиторий задач: ../../../project-service-main/internal/adapters/db/task_repository.go
- Репозиторий global user chats: ../../../project-service-main/internal/adapters/db/global_user_chat_repository.go
- Репозиторий кэша Redis: ../../../project-service-main/internal/adapters/cache/redis.go
- Схема БД (SQL): ../../../project-service-main/docs/db.txt
- Конфиг: ../../../project-service-main/internal/infra/config.go
- User Sync: ../../../project-service-main/internal/sync
- Chat Sync: ../../../project-service-main/internal/chatsync
