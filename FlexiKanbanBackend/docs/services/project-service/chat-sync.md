# Project Service - Chat Sync

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)


Назначение
- Принимать события чатов из Kafka и сохранять метаданные в таблицы *_chat_postgres.
- Обновлять recent_messages для чатов, чтобы project-service мог отдавать список чатов без доступа к chat-service.
- Дать возможность запускать project-service автономно без Kafka и chat-service через mock режим.


Режимы работы
- CHAT_SYNC_MODE=kafka (по умолчанию) - слушает Kafka и пишет данные чата в БД.
- CHAT_SYNC_MODE=mock - заполняет тестовые данные чатов и связок в локальной БД.
- CHAT_SYNC_MODE=disabled/off/none - полностью выключает синхронизацию.


Kafka
- Консьюмер читает сообщения ChatEvent из топика chat-events.
- При EVENT_TYPE_CHAT_CREATED upsert-ит метаданные в таблицы:
  - project_chat_postgres, kanban_chat_postgres, task_chat_postgres, user_chat_postgres
- При EVENT_TYPE_MESSAGE_SENT и EVENT_TYPE_MESSAGE_UPDATED обновляет recent_messages.
- Идентификация целевого объекта:
  - Пробует external_parent_id из события.
  - Если его нет, ищет chat_link по chat_id.
  - Для project/kanban/task работает fallback: если `chat_id` парсится как UUID, он может быть принят как ID сущности, даже если `chat_link` ещё не успел появиться.
  - Для user chat допускается, что chat_id равен UUID записи.

Переменные окружения Kafka
- KAFKA_CHAT_BOOTSTRAP_SERVERS - список брокеров.
- KAFKA_CHAT_TOPIC - топик (по умолчанию chat-events).
- KAFKA_CHAT_GROUP_ID - consumer group id.
- KAFKA_CHAT_RECENT_LIMIT - максимум сообщений в recent_messages (по умолчанию 20).


Mock режим
Mock режим нужен для локального тестирования project-service без Kafka, chat-service и других сервисов.
Он создаёт:
- mock пользователя в таблице users
- проект, доску, задачу
- записи в project_chat_postgres, kanban_chat_postgres, task_chat_postgres
- chat_link для всех трёх чатов
- chat_data_mapping для связки внешнего chat id
- по одному recent message в каждом чате

Это отличается от обычного runtime-сценария:
- в production project/kanban/task чаты не создаются при создании сущности;
- они материализуются лениво на первом `GET /projects/{id}/chats` для соответствующего scope;
- mock режим заполняет их заранее только для автономного запуска и тестирования UI/API без chat-service и Kafka.

Переменные окружения mock
- CHAT_SYNC_MOCK_USER_ID (UUID, по умолчанию 00000000-0000-0000-0000-000000000001)
- CHAT_SYNC_MOCK_USER_NAME
- CHAT_SYNC_MOCK_USER_EMAIL
- CHAT_SYNC_MOCK_USER_AVATAR_URL
- CHAT_SYNC_MOCK_PROJECT_ID (UUID)
- CHAT_SYNC_MOCK_KANBAN_ID (UUID)
- CHAT_SYNC_MOCK_TASK_ID (UUID)
- CHAT_SYNC_MOCK_PROJECT_CHAT_ID (строка)
- CHAT_SYNC_MOCK_KANBAN_CHAT_ID (строка)
- CHAT_SYNC_MOCK_TASK_CHAT_ID (строка)
- CHAT_SYNC_MOCK_PROJECT_CHAT_TITLE
- CHAT_SYNC_MOCK_KANBAN_CHAT_TITLE
- CHAT_SYNC_MOCK_TASK_CHAT_TITLE

Важно
- Для внешнего доступа в HTTP API используйте Bearer token с `user_id`, совпадающим с `CHAT_SYNC_MOCK_USER_ID`.
- `X-User-Id` допускается только для доверенных внутренних вызовов c `X-Internal-Token`.
- Mock режим не запускает Kafka и не требует chat-service.


Где смотреть
- Режимы: ../../../project-service-main/internal/chatsync/mode.go
- Конфиг: ../../../project-service-main/internal/chatsync/config.go
- Handler: ../../../project-service-main/internal/chatsync/handler.go
- Mock seed: ../../../project-service-main/internal/chatsync/mock.go
- Repo: ../../../project-service-main/internal/chatsync/repository.go
- Подключение: ../../../project-service-main/cmd/project-service/main.go
