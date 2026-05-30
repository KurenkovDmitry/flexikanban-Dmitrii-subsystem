# Notification Service - конфигурация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Notification Service](README.md)
- Разделы: [config](config.md) | [flow](flow.md) | [templates](templates.md)


Основные переменные
- NOTIFICATION_HTTP_HOST / NOTIFICATION_HTTP_PORT - HTTP bind сервиса.
- POSTGRES_DSN - подключение к PostgreSQL (хранилище настроек и delivery-log).
- PROJECT_SERVICE_GRPC_TARGET - gRPC target `project-service` (по умолчанию `project-service:9094`).
- PROJECT_SERVICE_INTERNAL_TOKEN - internal токен для запроса кандидатов уведомлений.
- PROJECT_SERVICE_GRPC_BATCH_SIZE - желаемый размер батча при чтении кандидатов из gRPC stream (по умолчанию `500`, верхняя граница на стороне `project-service` - `5000`).
- PROJECT_SERVICE_GRPC_TIMEOUT_SECONDS - deadline одного gRPC запроса чтения кандидатов (по умолчанию `60`).
- NOTIFICATION_SCAN_INTERVAL_MINUTES - сетка запуска планировщика (по умолчанию 60 минут).
- NOTIFICATION_SCAN_WINDOW_HOURS - окно просмотра задач вперед.
- NOTIFICATION_SCAN_PAST_HOURS - окно просмотра назад (для просроченных).
- NOTIFICATION_DEFAULT_DELIVERY_HOUR - дефолтный час отправки (0..23).
- NOTIFICATION_DEFAULT_TIMEZONE - дефолтная таймзона.
- NOTIFICATION_DELIVERY_SLOTS - начальная сетка слотов времени (формат `HH:MM,HH:MM,...`).
- NOTIFICATION_USER_SERVICE_BASE_URL или USER_SERVICE_BASE_URL - base URL `user-service` для SSO-проверки Bearer access token на user-facing endpoint-ах.
- NOTIFICATION_USER_SERVICE_TIMEOUT_SECONDS - timeout запроса к `user-service` для SSO/profile lookup.
- NOTIFICATION_ADMIN_TOKEN - токен для admin API управления слотами (`X-Admin-Token`).
- ADMIN_PANEL_REQUEST_SIGNING_SECRET или NOTIFICATION_ADMIN_PANEL_SIGNING_SECRET - HMAC-секрет для проверки `X-Admin-Panel-*` на admin REST endpoint-ах.
- FRONTEND_BASE_URL - базовый URL фронта для ссылок в письме.
- KAFKA_EMAIL_BOOTSTRAP_SERVERS - Kafka bootstrap.
- KAFKA_EMAIL_TOPIC - Kafka topic для email (по умолчанию `email-proto`).
- SCHEMA_REGISTRY_URL - URL Schema Registry.
- LOG_LEVEL - уровень логирования.

Где смотреть
- Точка входа: ../../../notification-service/src/main.py
- gRPC client: ../../../notification-service/src/project_client.py
- Фильтрация technical opt-in upstream: ../../../project-service-main/internal/adapters/db/notification_repository.go
- user sync контракт: ../../../user-service/src/main/proto/UserSyncService.proto
