# Project Service (project-service-main) - техническая документация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [архитектура](architecture.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)


Кратко, что делает сервис
- Отвечает за CRUD проектов, порядок проектов пользователя и файлы проекта.
- Управляет досками/листами проекта, колонками и задачами: создание, сортировка, стилизация, шаблоны, файлы.
- Поддерживает recommendation-layer для project/board/column templates.
- Поддерживает draft recommendation endpoints для проекта, доски и колонки без обязательного сохранения сущности перед подбором шаблона.
- Поддерживает nested template flow: project template -> `boards[].columns[].tasks`, board template -> `columns[].tasks`, column template -> `tasks` + `group_key`.
- Поддерживает DWH server-side слой: профиль проекта, quality hints и bootstrap workflow.
- Поддерживает аватары проектов (загрузка/получение/удаление).
- Управляет приглашениями пользователей в проекты по email и подтверждением доступа.
- Выдаёт WS токены и транслирует события по проектам/доскам.
- Лениво материализует чаты для project/board/task по первому `GET /projects/{id}/chats`, хранит связи и выдаёт chat-token для chat-service.
- Поддерживает project-scoped direct user chats: поиск собеседника среди всех участников проекта, детерминированный direct chat и self-invite link/QR.
- Поддерживает global direct user chats: server-side recent list для личных сообщений через `GET /chats/user/recent`, сортировку по последней активности и дедупликацию по собеседнику.
- Работает по HTTP (REST), хранит данные в PostgreSQL и файлы в локальном файловом хранилище.
- Для пользовательских Bearer JWT сервис теперь учитывает optional `session_id`: если сессия уже завершена в `user-service`, ближайший защищённый запрос в `project-service` тоже перестаёт проходить, не дожидаясь полного TTL access token.
- Поддерживает `feature_store` как read-model производных признаков проекта для рекомендаций и будущей аналитики.
- Может синхронизировать пользователей через Kafka, но это поведение можно отключить или заменить мок‑режимом для автономного запуска.
- Может синхронизировать чаты через Kafka, а также поддерживает mock‑режим для автономного запуска без Kafka.

Архитектура и слои (сверху вниз)
- HTTP слой (internal/adapters/http): роутинг, валидация входных параметров, маппинг ошибок домена в HTTP коды.
- Application слой (internal/app): бизнес‑правила, лимиты, проверка входных данных, оркестрация операций с БД и файлами.
- Domain слой (internal/domain): структуры Project/ProjectFile и ошибки домена.
- Инфраструктура/адаптеры (internal/adapters/db, internal/adapters/storage): Postgres‑репозиторий и локальное файловое хранилище.
- WebSocket (internal/adapters/websocket): хаб/клиенты и короткоживущие HMAC токены.
- Приглашения (internal/invite + internal/kafka): публикация email‑сообщений в Kafka с использованием schema registry.
- User Sync (internal/sync + internal/kafka): синхронизация пользовательских профилей в локальную таблицу users (опционально).
- Chat Sync (internal/chatsync + internal/kafka): синхронизация чатов и recent_messages в таблицы *_chat_postgres (опционально).
- Internal gRPC notification stream (internal/adapters/grpc): server-streaming выдача reminder candidates для `notification-service`.
- Moderation (internal/moderation + internal/kafka): публикация jobs в Kafka и применение results в `*_moderated` поля.
- Feature store (internal/adapters/db + internal/app): пересчёт derived-признаков проекта после mutation-операций.
- DWH analytics (internal/app): классификация DWH-проектов, quality hints и идемпотентный bootstrap досок/колонок.

Особенности досок, колонок и задач
- Доска хранит тип в status.type, чтобы в будущем поддержать другие типы листов, не только kanban.
- Порядок досок хранится в status.order и обновляется при reorder.
- Колонки хранят цвет отдельно, а лимиты и поведение - в columns.status (wip_limit, soft_limit, hard_limit, collapsed, locked, auto_archive).
- Порядок колонок хранится в columns.position (JSON с ключом group_key, по умолчанию default).
- При применении `template_id` для проекта/доски/колонки backend может автоматически материализовать вложенные дочерние сущности из `structure` шаблона.
- Стандартные recommended templates в БД обновлены до nested-формата, поэтому recommendation flow возвращает шаблоны с полной рабочей заготовкой, а не только верхний уровень полей.
- Порядок задач хранится в kanban_task.status.order, перемещение между колонками обновляет kanban_task_column.
- parent_tasks_id формирует цепочки зависимостей: задача не может быть отмечена done, пока зависимости не выполнены.
- sub_project_id связывает задачу с отдельным проектом; если все задачи под‑проекта выполнены, задача отображается как done автоматически.
- Поиск задач поддерживает режимы level и deep; в deep результаты содержат path с цепочкой переходов и учитывают breadcrumb-path проекта/доски.
- Поиск ранжирует результаты по релевантности и учитывает метаданные задачи, ошибочную раскладку, смешанную раскладку и опечатки внутри слов.
- Плановые даты задач хранятся в kanban_task_time.start_date/end_date и используются для подсчёта просрочек.
- Настройка времени уведомления: project.task_reminder_frequency + status.notify_before на уровне доски/колонки/задачи.
- В ответах проектов доступны метрики overdue_tasks/due_soon_tasks с вариантами учета подпроектов.
- При создании/обновлении задач сервис может вернуть alerts, если сроки задачи выходят за пределы спринта родительской задачи.
- `project_status` участвует в runtime-сценарии проекта и в извлечении derived-сигналов для `feature_store`.
- Seed-слои архитектуры включают `DWH`; сигналы архитектуры и `feature_store` используются в рекомендациях шаблонов.
- Для DWH workflow доски и колонки остаются обычными `kanban`/`columns`, а профиль и стадия описываются через `status.workflow`, `status.domain_profile`, `status.dwh_stage`, `status.dwh_phase`.
- DWH bootstrap дополнительно пытается записать профиль проекта в `project_status`; факт применения отражается в `project_status_applied` ответа.

HTTP API (основные маршруты)
- Для внешних вызовов используйте `Authorization: Bearer <access-token user-service>`.
- Параметр `user_id` в query/body больше не используется для аутентификации (если передан, считается ошибкой).
- `X-User-Id` допускается только для внутренних доверенных вызовов вместе с `X-Internal-Token`.
- GET /projects?user_id=... - список проектов пользователя.
- POST /projects - создание проекта.
- PUT /projects/reorder - обновление порядка проектов.
- POST /projects/{id}/templates - создать шаблон из проекта.
- GET /projects/templates?user_id=... - список шаблонов проектов.
- GET /projects/templates/{templateID}?user_id=... - получить шаблон проекта.
- DELETE /projects/templates/{templateID}?user_id=... - удалить свой шаблон проекта.
- GET /projects/{id}?user_id=... - получить проект с файлами.
- PUT /projects/{id} - обновить поля проекта.
- DELETE /projects/{id}?user_id=... - мягкое удаление (is_deleted=true).
- POST /projects/{id}/avatar?user_id=... - загрузить аватар проекта.
- GET /projects/{id}/avatar?user_id=... - получить аватар проекта.
- DELETE /projects/{id}/avatar?user_id=... - удалить аватар проекта.
- POST /projects/{id}/invitations - пригласить пользователя по email в root-проект и при необходимости сразу в выбранные/all nested подпроекты.
- POST /projects/invitations/confirm - подтвердить приглашение по token.
- GET /projects/{id}/files?user_id=... - список файлов проекта.
- POST /projects/{id}/files?user_id=... - загрузка файла (multipart/form-data, поле file).
- GET /projects/files/{fileID}?user_id=... - скачивание файла.
- DELETE /projects/files/{fileID}?user_id=... - удаление файла.
- POST /projects/{id}/ws/token - получить WS токен проекта.
- GET /projects/{id}/ws?token=... - WebSocket поток событий проекта.
- POST /projects/{id}/boards/{boardID}/ws/token - получить WS токен доски.
- GET /projects/{id}/boards/{boardID}/ws?token=... - WebSocket поток событий доски.
- POST /projects/{id}/chats - ручное создание связки чата; стандартный сценарий project/board/task обычно использует ленивую материализацию через GET.
- GET /projects/{id}/chats?user_id=...&board_id=...&task_id=... - список чатов для scope; если project/board/task чат ещё не создан, он материализуется на первом запросе.
- POST /projects/{id}/chats/{chatID}/token - получить chat-token для chat-service.
- POST /projects/internal/chats/token/validate - внутренний validate для chat-service.
- GET /chats/user/recent - server-side recent global DM list; Bearer access token обязателен, `chat token` не нужен, ответ сортируется по последней активности и при отсутствии чатов возвращает `200` с пустым списком.
- GET /projects/{id}/user-chats/interlocutors - поиск участников проекта для direct user chat.
- POST /projects/{id}/user-chats/direct - создание или переиспользование direct user chat.
- GET /projects/{id}/user-chats/self-invite - получение self-invite link/QR для direct user chat.
- POST /projects/{id}/user-chats/invitations/resolve - resolve invite и открытие direct user chat.
- GET /projects/{id}/boards/{boardID}/columns?user_id=... - список колонок доски.
- POST /projects/{id}/boards/{boardID}/columns - создание колонки (можно с template_id).
- PUT /projects/{id}/boards/{boardID}/columns/reorder - обновление порядка колонок.
- GET /projects/{id}/boards/{boardID}/columns/{columnID}?user_id=... - получить колонку.
- PUT /projects/{id}/boards/{boardID}/columns/{columnID} - обновить колонку.
- DELETE /projects/{id}/boards/{boardID}/columns/{columnID}?user_id=... - мягкое удаление колонки.
- POST /projects/{id}/boards/{boardID}/columns/{columnID}/duplicate - создать копию колонки.
- POST /projects/{id}/boards/{boardID}/tasks/search - поиск задач; deep-mode пропускает недоступные подпроекты вместо ошибки на всей операции.
- POST /projects/{id}/boards/{boardID}/tasks - создание задачи.
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}?user_id=... - получить задачу.
- PUT /projects/{id}/boards/{boardID}/tasks/{taskID} - обновить задачу.
- DELETE /projects/{id}/boards/{boardID}/tasks/{taskID}?user_id=... - мягкое удаление задачи.
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/move - перемещение/переупорядочивание задачи.
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/subproject - создать под‑проект и связать с задачей.
- POST /projects/templates/recommended - рекомендации project templates для draft/new project.
- GET /projects/{id}/templates/recommended - рекомендации project templates по уже существующему проекту.
- POST /projects/{id}/boards/templates/recommended - рекомендации board templates для draft/new board.
- POST /projects/{id}/boards/{boardID}/columns/templates/recommended - рекомендации column templates для draft/new column.
- GET /projects/{id}/dwh/insights - DWH analytics по проекту.
- GET /projects/{id}/dwh/quality-hints - DWH quality hints.
- POST /projects/{id}/dwh/bootstrap - идемпотентный bootstrap DWH workflow.
- GET /projects/{id}/boards/{boardID}/templates/recommended - рекомендации board templates по текущей доске.
- GET /projects/{id}/boards/{boardID}/columns/{columnID}/templates/recommended - рекомендации column templates по текущей колонке.
- CreateProject / CreateBoard / CreateColumn с `template_id` теперь разворачивают nested-содержимое шаблона, если оно сохранено в `structure`.
- GET /swagger/* - Swagger UI (swaggo).

Форматы запросов/ответов и обязательные поля
- Идентификация пользователя берётся из валидного Bearer JWT (`user_id` claim).
- Внутренние сервисные вызовы могут передавать `X-User-Id`, но только при корректном `X-Internal-Token`.
- CreateProject: `title` (обязательный без `template_id`), опционально `template_id`, `comment`, `board_style`, `visible_for_roles`, `task_reminder_frequency`, `task_reminder_next_send`; при nested project template дополнительно создаются доски/колонки/задачи.
- UpdateProject: хотя бы одно изменяемое поле.
- ReorderProjects: список `project_ids` (уникальные UUID).
- UploadFile: multipart/form-data, поле file; дополнительные файлы не поддерживаются.

Валидация и лимиты
- Максимум проектов на пользователя: 10 (MaxProjectsPerUser).
- Максимум файлов на проект: 50 (MaxFilesPerProject).
- Максимальный размер файла: 20 MiB (MaxFileSizeBytes).
- Максимальный размер multipart‑запроса: 21 MiB (MaxUploadRequestBytes).
- Ограничения на заголовки/строки:
  - title: до 120 символов, без HTML‑тегов и управляющих символов.
  - comment: до 2000 символов, без HTML‑тегов и управляющих символов.
  - task_reminder_frequency: до 64 символов.
  - board_style: JSON до 8192 байт.
  - visible_for_roles: до 50 ролей, каждая до 64 символов.
- Поддерживаемые форматы файлов:
  - JPG/JPEG, PNG, HEIC/HEIF, PDF, SVG, ZIP.
  - Проверка сигнатуры файла (sniff) и расширения.
  - PDF проверяется на опасные действия (javascript, embeddedfile и т.п.).
  - SVG проверяется на опасные теги/атрибуты (script, foreignobject, on* и т.п.).
  - ZIP проверяется от zip‑bomb: количество файлов, суммарный распакованный размер, коэффициент сжатия, безопасные имена.

Хранение файлов
- Файлы сохраняются в FILES_PATH с gzip‑сжатием.
- Путь хранения: {FILES_PATH}/{projectID}/files/{fileID}.gz (относительный путь сохраняется в БД).
- При чтении файл распаковывается «на лету» и отдаётся как attachment.
- Аватар проекта хранится как файл и отдаётся по /projects/{id}/avatar.

Хранение данных в PostgreSQL
- Таблица project - основные поля проекта; удаление логическое (is_deleted).
- Таблица project.title_moderated/comment_moderated - результат асинхронной модерации.
- Таблица project.is_favorite - признак избранного проекта.
- Таблица project_position - порядок проектов, хранится как JSON с ключом order.
- Таблица project.avatar_path / project.avatar_file_type - хранение пути и типа аватара проекта.
- Таблица project_status - отдельное JSON-состояние жизненного цикла проекта.
- Таблица project_file - метаданные файлов проекта.
- Таблица project_template - шаблоны проектов.
- Таблица kanban - доски/листы проекта.
- Таблица columns - колонки досок (цвет, позиция, статус, видимость по ролям).
- Таблица kanban_template - шаблоны досок.
- Таблица column_template - шаблоны колонок.
- Таблица kanban_task - задачи досок, расширяемые через JSON status/sprint.
- Таблица kanban_task.title_moderated/description_moderated/comment_moderated - результат асинхронной модерации.
- Таблица kanban_task.sub_project_id - ссылка на под‑проект задачи (если задача раскрывается в отдельный проект).
- Таблица kanban_task_time - плановые даты задач (start_date/end_date).
- Таблица kanban_task_column - привязка задачи к колонке.
- Таблица kanban_task_files - вложения задач.
- Таблица invitation - приглашения пользователей в проект (access_rights + is_active).
- Таблица invitation_token - токены подтверждения приглашений, включая `target_project_ids` для multi-project invite scope.
- Таблица chat_link - связи чатов с проектом/доской/задачей; для стандартных project/kanban/task scope действует уникальность по scope, а `chat_id` детерминированно равен ID сущности.
- Таблица feature_store - вычисленные признаки проекта для recommendation-layer и будущих аналитических сценариев.
- Таблица users - локальные данные пользователя для синхронизации.
- Сортировка списка проектов: по position->>'order' (если есть), затем по title.

Ошибки и HTTP‑коды
- 400: некорректные входные данные.
- 403: запрет (ErrUnauthorized).
- 404: объект не найден.
- 409: превышение лимитов.
- 413: слишком большой файл.
- 415: неподдерживаемый формат файла.
- 500: внутренняя ошибка.

User Sync и автономный запуск
- По умолчанию синхронизация пользователей включена и использует Kafka.
- USER_SYNC_MODE управляет режимом:
  - kafka (по умолчанию) - полноценная синхронизация через Kafka.
  - mock - Kafka не используется, создаётся тестовый пользователь в локальной БД.
  - disabled/off/none - синхронизация выключена полностью.
- В mock режиме можно задать параметры пользователя:
  - USER_SYNC_MOCK_ID (UUID, по умолчанию 00000000-0000-0000-0000-000000000001)
  - USER_SYNC_MOCK_NAME (по умолчанию Standalone User)
  - USER_SYNC_MOCK_EMAIL (по умолчанию standalone@example.local)
  - USER_SYNC_MOCK_AVATAR_URL (опционально)
- Это позволяет запускать сервис отдельно от user‑service и Kafka, использовать один фиксированный user_id для тестов.

Chat Sync и автономный запуск
- По умолчанию синхронизация чатов включена и использует Kafka.
- CHAT_SYNC_MODE управляет режимом:
  - kafka (по умолчанию) - синхронизация через Kafka (chat-events).
  - mock - создаёт тестовые чаты и связи в локальной БД.
  - disabled/off/none - синхронизация выключена полностью.
- Mock режим добавляет:
  - проект, доску, задачу
  - записи в project_chat_postgres, kanban_chat_postgres, task_chat_postgres
  - chat_link и chat_data_mapping
  - recent_messages с одной записью

Переменные окружения
- HTTP_ADDR - адрес HTTP сервера (например, :8082).
- POSTGRES_DSN - строка подключения к PostgreSQL (обязательно).
- AUTH_JWT_ISSUER - ожидаемый issuer access token из user-service.
- AUTH_JWT_AUDIENCE - ожидаемый audience access token.
- AUTH_JWT_JWKS_URL - URL JWKS user-service (по умолчанию `http://user-service:8080/.well-known/jwks.json`).
- AUTH_JWT_PUBLIC_KEY_PEM - альтернатива JWKS: RSA public key PEM (опционально).
- AUTH_JWT_JWKS_CACHE_TTL - TTL кэша JWKS ключей (по умолчанию `10m`).
- AUTH_JWT_HTTP_TIMEOUT - таймаут загрузки JWKS (по умолчанию `3s`).
- При наличии `session_id` в access token сервис дополнительно сверяет bearer через `user-service /api/users/profile/me`. Поэтому для корректного fail-closed logout важно, чтобы HTTP-доступ до `user-service` был живым хотя бы в пределах обычного auth-контракта.
- PROJECT_AUTH_INTERNAL_TOKEN - токен доверенных внутренних вызовов для `X-User-Id` режима.
- ADMIN_PANEL_REQUEST_SIGNING_SECRET или PROJECT_ADMIN_PANEL_SIGNING_SECRET - HMAC-секрет для admin-panel attestation на `GET /projects` при trusted internal доступе.
- USER_SAFE_MODE_CACHE_TTL - TTL кэша safe mode из локальной таблицы `users` (по умолчанию `5s`; fallback: `USER_SERVICE_SAFE_MODE_CACHE_TTL`).
- PROJECT_REDIS_ADDR - адрес Redis для кэша проектов (например, `project-service-redis:6379`).
- PROJECT_REDIS_PASSWORD - пароль Redis (если включён на сервере Redis).
- PROJECT_REDIS_DB - индекс Redis DB для project-service (по умолчанию `0`).
- PROJECT_REDIS_TTL - TTL кэша проекта (по умолчанию `5m`).
- PROJECT_CHAT_SERVICE_GRPC_ADDR / CHAT_SERVICE_GRPC_ADDR - gRPC адрес chat-service для синхронного ленивого создания project/board/task чатов (по умолчанию `chat-service:9095`).
- PROJECT_CHAT_SERVICE_URL / CHAT_SERVICE_URL - HTTP fallback для ленивого создания чатов, если gRPC не используется.
- PROJECT_CHAT_SERVICE_INTERNAL_TOKEN / CHAT_INTERNAL_TOKEN - внутренний токен `X-Internal-Token` для HTTP fallback вызова chat-service.
- PROJECT_CHAT_SERVICE_TIMEOUT - таймаут gRPC/HTTP запроса к chat-service при ленивом создании чата (по умолчанию `3s`).
- PROJECT_GRPC_ENABLED - включает внутренний gRPC server `project-service` (по умолчанию `true`).
- PROJECT_GRPC_ADDR - bind address внутреннего gRPC server (по умолчанию `:9094`).
- PROJECT_GRPC_ENABLE_REFLECTION - включает grpc reflection для внутренней сети.
- NOTIFICATION_INTERNAL_TOKEN - токен для internal gRPC метода `StreamCandidates`, который читает `notification-service`.
- PROJECT_USER_CHAT_INVITE_BASE_URL - базовый URL для invite-ссылки direct user chat; если не задан, backend возвращает относительный `/friends/invite`.
- FILES_PATH - путь к файловому хранилищу (по умолчанию ./data/files).
- ALLOWED_ORIGINS - CORS разрешённые Origin (через запятую), "*" разрешает все; если не задано, разрешён только Origin с тем же host.
- MIGRATIONS_ENABLED - включить авто‑миграции при запуске (по умолчанию true).
- MIGRATIONS_PATH - путь к SQL миграциям (по умолчанию ./migrations или /migrations).
- WS_TOKEN_SECRET - секрет для подписи WS/chat токенов (HMAC).
- WS_TOKEN_TTL / WS_TOKEN_TTL_SECONDS - TTL для WS/chat токенов (по умолчанию 60s).
- WS_TOKEN_SINGLE_USE - одноразовые токены (по умолчанию true).
- WS_INTERNAL_TOKEN - внутренний токен для validate‑эндпоинта чатов (X-Internal-Token).
- USER_SYNC_MODE - режим синхронизации пользователей (kafka/mock/disabled).
- USER_SYNC_MOCK_* - параметры мок‑пользователя (см. выше).
- CHAT_SYNC_MODE - режим синхронизации чатов (kafka/mock/disabled).
- CHAT_SYNC_MOCK_* - параметры мок‑чатов и связанных сущностей (см. chat-sync.md).
- KAFKA_USER_SYNC_BOOTSTRAP_SERVERS, KAFKA_USER_SYNC_TOPIC, KAFKA_USER_SYNC_ACK_TOPIC, KAFKA_USER_SYNC_GROUP_ID - настройки Kafka для user sync.
- KAFKA_CHAT_BOOTSTRAP_SERVERS, KAFKA_CHAT_TOPIC, KAFKA_CHAT_GROUP_ID, KAFKA_CHAT_RECENT_LIMIT - настройки Kafka для chat sync.
- KAFKA_EMAIL_BOOTSTRAP_SERVERS - Kafka brokers для отправки email‑событий.
- KAFKA_EMAIL_TOPIC - Kafka topic для email‑сообщений (protobuf + schema registry).
- MODERATION_ENABLED - включить pipeline модерации для project-service.
- MODERATION_KAFKA_BROKERS - Kafka brokers для moderation topics.
- MODERATION_KAFKA_JOBS_TOPIC - topic входящих jobs (`moderation-jobs`).
- MODERATION_KAFKA_RESULTS_TOPIC - topic результатов (`moderation-results`).
- MODERATION_KAFKA_GROUP_ID - consumer group для чтения результатов.
- MODERATION_KAFKA_PARTITIONS - число partitions при auto-create moderation topics.
- MODERATION_SOURCE_SERVICE - имя сервиса в moderation payload (`project-service`).
- SCHEMA_REGISTRY_URL - URL schema registry для email‑payload.
- INVITE_BASE_URL - базовый URL для формирования ссылки подтверждения.
- INVITE_TOKEN_TTL / INVITE_TOKEN_TTL_HOURS - срок жизни токена приглашения.

Запуск отдельно от всей системы
- Минимум: Postgres + проектный сервис.
- Рекомендуемый набор env для автономного запуска:
  - POSTGRES_DSN=postgres://...
  - PROJECT_REDIS_ADDR=project-service-redis:6379
  - HTTP_ADDR=:8082
  - FILES_PATH=./data/files
  - MIGRATIONS_ENABLED=true
  - USER_SYNC_MODE=mock
- Для запросов используйте Bearer токен user-service с `user_id`, совпадающим с `USER_SYNC_MOCK_ID`.

Изменения 2026-03-23: feature_store, рекомендации шаблонов и direct user chats
- Цель: перестать держать `feature_store` пустой заготовкой, расширить recommendation-layer и дать backend-сценарий direct user chats внутри проекта.
- Что изменилось:
  - `feature_store` теперь хранит вычисленные признаки проекта, а не сырые Kafka-события.
  - В seed-слои архитектуры добавлен `DWH`.
  - Рекомендации шаблонов работают не только для проектов, но и для досок и колонок.
  - Поиск задач учитывает метаданные, ошибочную раскладку, смешанную раскладку и опечатки.
  - Для direct user chats появились поиск участников проекта, deterministic `chat_id`, self-invite link/QR и resolve invite.
- Как это обновляется:
  - `feature_store` пересчитывается после изменений проекта, доски, задачи, архитектурной записи и подтверждения инвайта.
  - Project recommendations используют `architecture_entry` + `feature_store`.
  - Board/column recommendations используют `board_type`, ключи из `status`, стили и проектные сигналы.
- Что пока остаётся backend-only:
  - `feature_store`, архитектурные seed-слои и recommendation-layer можно использовать без отдельного фронтового UX.
  - `task_note` пока не встроен в runtime-сценарий архитектуры.

Изменения 2026-03-04: Redis + batch в Project Service
- Цель: снизить нагрузку на PostgreSQL и убрать N+1 в рекурсивных сценариях без изменения фронтенд API.
- Добавлено в код:
  - `internal/ports/project_cache.go` - новый интерфейс кэша проектов.
  - `internal/adapters/cache/redis.go` - Redis реализация (`MGET`, pipeline `SET`, invalidate).
  - `internal/ports/project_repo.go` - новый метод `GetByIDs`.
  - `internal/adapters/db/project_repository.go` - batch SQL `GetByIDs` через `WHERE id = ANY($1)`.
  - `internal/app/project_loader.go` - общий путь загрузки `cache -> batch DB -> fill cache`.
  - `internal/app/project_stats.go` - батч-загрузка подпроектов в расчёте статистики.
  - `internal/app/task_usecase.go` - батч-загрузка подпроектов в deep-search задач.
  - `internal/app/project_usecase.go` - инвалидация/прогрев кэша на mutate-операциях проекта.
  - `internal/infra/config.go` + `cmd/project-service/main.go` - конфиг и инициализация Redis с fallback.
- Безопасность/доступ:
  - проверки доступа в чувствительных write-путях (`CreateTask`, `UpdateTask`, `CreateTemplateFromProject`, `UploadFile`) продолжают идти напрямую в БД через `GetByID`;
  - Redis используется в read-heavy путях и для ускорения batch-доступа;
  - read-heavy nested-пути (`deep search`, project stats, auto-done по подпроектам) теперь пропускают недоступные ветки и работают только по доступному пользователю scope.

Изменения в compose и env
- `docker-compose.yml`:
  - добавлен отдельный сервис `project-service-redis` (redis:7-alpine + healthcheck + volume);
  - `project-service` получил `PROJECT_REDIS_*` env и `depends_on` на `project-service-redis`.
- `docker-compose.project-service-standalone.yml`:
  - добавлены `PROJECT_REDIS_*`;
  - добавлен сервис `project-service-redis` и volume.
- `.env-shablon`:
  - добавлены `PROJECT_REDIS_ADDR`, `PROJECT_REDIS_PASSWORD`, `PROJECT_REDIS_DB`, `PROJECT_REDIS_TTL`.

Изменения 2026-03-09: ленивое создание чатов + защита от дублей
- Цель: перестать создавать project/board/task чаты заранее и убрать дубли при одновременном первом обращении.
- Что изменилось в поведении:
  - при создании проекта, доски и задачи чат больше не создаётся автоматически;
  - стандартный клиентский сценарий для project/board/task теперь такой:
    1. `GET /projects/{id}/chats` без query-параметров для project chat;
    2. `GET /projects/{id}/chats?board_id={boardID}` для board chat;
    3. `GET /projects/{id}/chats?board_id={boardID}&task_id={taskID}` для task chat;
    4. после этого `POST /projects/{id}/chats/{chatID}/token`.
  - `POST /projects/{id}/chats/{chatID}/token` теперь тоже умеет лениво материализовать стандартный project/board/task чат, если `chat_id` совпадает с ID сущности.
  - `chat_id` для стандартных scope-чатов детерминированный:
    - project -> `project_id`
    - kanban -> `board_id`
    - task -> `task_id`
  - вызов `chat-service` для materialize теперь идёт синхронно через gRPC `CreateChat`, HTTP оставлен только как fallback.
- Защита от дублей:
  - перед созданием выполняется точечный поиск `GetByScopeForUser`;
  - конкурентный первый запрос сериализуется через `pg_advisory_xact_lock`;
  - в БД добавлены частичные уникальные индексы на project/board/task scope и миграция очистки старых дублей.

Как включать и деплоить (пошагово)
1. Обновить код на сервере.
2. Проверить/заполнить env:
   - `PROJECT_REDIS_ADDR=project-service-redis:6379`
   - `PROJECT_REDIS_PASSWORD` (если нужен)
   - `PROJECT_REDIS_DB=0`
   - `PROJECT_REDIS_TTL=5m`
3. Пересобрать и поднять только нужные сервисы:
   - `docker compose up -d --build project-service-redis project-service`
4. Проверить здоровье:
   - `docker compose logs -f project-service-redis`
   - `docker compose logs -f project-service`
   - `docker compose exec project-service-redis redis-cli ping` (ожидается `PONG`)
5. Проверить функционал:
   - список проектов, deep-search задач, расчёт статистики по подпроектам.

Изменения 2026-03-04: SSO + безопасная авторизация запросов
- Цель: убрать spoofing через `X-User-Id` и перейти на верификацию JWT user-service.
- Добавлено в код:
  - `internal/adapters/http/jwt_verifier.go` - верификатор RS256 токенов (`iss`, `aud`, `kid`, JWKS cache).
  - `internal/adapters/http/middleware.go` - авторизация через Bearer JWT по умолчанию.
  - `internal/adapters/http/middleware.go` - отдельный доверенный режим `X-Internal-Token + X-User-Id`.
  - `cmd/project-service/main.go` + `internal/infra/config.go` - конфиг `AUTH_JWT_*` и `PROJECT_AUTH_INTERNAL_TOKEN`.
- Что изменилось в поведении:
  - внешний клиент без Bearer JWT получает `401`;
  - `X-User-Id` без валидного `X-Internal-Token` больше не даёт доступ;
  - safe mode берётся из верифицированного токена и затем уточняется по локально синхронизированной таблице `users.safe_mode` (без runtime-запросов в user-service).

Как включать и деплоить SSO (пошагово)
1. Обновить env:
   - `JWT_ISSUER`, `JWT_AUDIENCE` для `user-service`;
   - `AUTH_JWT_ISSUER`, `AUTH_JWT_AUDIENCE`, `AUTH_JWT_JWKS_URL` для `project-service`;
   - `PROJECT_AUTH_INTERNAL_TOKEN` (длинный секрет, только серверы).
2. Перезапустить `user-service` и проверить:
   - `/.well-known/openid-configuration`;
   - `/.well-known/jwks.json`.
3. Перезапустить `project-service`:
   - `docker compose up -d --build project-service`.
4. Если используется admin-panel user-insights:
   - передать тот же `PROJECT_AUTH_INTERNAL_TOKEN` в `admin-panel`;
   - перезапустить `admin-panel`.
5. Проверить сценарии:
   - внешние запросы только с Bearer;
   - user-access insights в админке;
   - для project/board/task сначала `GET /projects/{id}/chats` для нужного scope, затем выдача chat-token и его валидация через internal endpoint.

Как действовать при проблеме с Redis
- В текущей реализации есть fallback: если Redis недоступен при старте, `project-service` логирует предупреждение и продолжает работу без кэша.
- Для аварийного отключения кэша:
  - удалить/очистить `PROJECT_REDIS_ADDR` и перезапустить `project-service`;
  - либо остановить `project-service-redis` и убедиться, что сервис работает в fallback режиме.
