# Chat Service - API

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Chat Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [data](data.md)


HTTP (административные и REST маршруты)
- GET /healthz - health check.
- POST /internal/schema - создать схему Cassandra (требует X-Internal-Token).
- GET /api/v1/user-chats/interlocutors - поиск собеседников среди уже существующих user-chat (требует user-chat token/viewer auth).
- GET /api/v1/user-chats/self-invite - получить self-invite link/QR и proxied avatar для user-chat (требует user-chat token/viewer auth).
- POST /api/v1/user-chats/{chatID}/self-invite - опубликовать self-invite сообщением в user-chat (требует chat-token).
- POST /api/v1/chats - создать чат (требует X-Internal-Token).
- GET /api/v1/chats/{chatType}/{chatID} - получить чат (требует chat-token).
- POST /api/v1/chats/{chatType}/{chatID}/messages - добавить сообщение (требует chat-token).
  - Поддерживает 2 режима:
    - `application/json` (обычный текстовый post message),
    - `multipart/form-data` (текст + вложения).
- PUT /api/v1/chats/messages/{messageId} - отредактировать текст сообщения (требует chat-token).
  - Текст редактирует только автор сообщения.
  - Токен берёт `chat_id`/`chat_type` из claims, поэтому они не дублируются в path.
- GET /api/v1/chats/{chatType}/{chatID}/messages - список сообщений (требует chat-token).
- GET /api/v1/chats/{chatType}/{chatID}/attachments/{storageName} - скачать вложение (требует chat-token).
- GET /api/v1/chats/{chatType}/{chatID}/avatars/{signature}/{payload} - скачать аватар по подписанному proxy-URL; chat-token не обязателен.
- GET /api/v1/chats/{chatType}/{chatID}/ws?token=... - WS поток сообщений (требует chat-token).
- GET /swagger/* - Swagger UI.

gRPC (ChatService)
- InitializeSchema
- CreateChat
- GetChat
- PostMessage
- ListMessages

Авторизация
- Chat-token выдаётся через project-service: POST /projects/{id}/chats/{chatID}/token.
- Для стандартных project/board/task чатов перед этим нужно сначала вызвать `GET /projects/{id}/chats` в project-service для нужного scope, чтобы материализовать `chat_link`.
- `POST /projects/{id}/chats/{chatID}/token` сам чат не создаёт.
- Для `GET /api/v1/user-chats/interlocutors` и `GET /api/v1/user-chats/self-invite` нужен viewer access к user-chat, то есть тот же chat-token user-чата.
- В chat-service токен можно передавать:
  - query `token`
  - header `X-Chat-Token`
  - `Authorization: Bearer <token>`

Safe mode в сообщениях
- Флаг `safe_mode` приходит из chat-token (его прокидывает project-service).
- В обычном режиме возвращается исходный `content`.
- В safe mode сервис пытается дождаться `content_moderated`:
  - если данные готовы, в `content` возвращается moderated-текст;
  - если таймаут вышел, ответ содержит `moderation_pending=true` и `moderation_notice`.
- В safe mode до завершения модерации исходный текст не возвращается:
  - вместо него отдается `content="Content is being moderated"`.
- Для `POST /messages` применяется та же логика ожидания (в пределах timeout), и при таймауте также возвращаются `moderation_pending`/`moderation_notice`.
- Для `PUT /chats/messages/{messageId}` применяется та же логика ожидания в safe mode.
- Для каждого сообщения дополнительно возвращается `moderation_status`.
- Сообщения без текста, но с вложениями, в safe mode не блокируются ожиданием moderated-content.
- Когда результат модерации приходит позже HTTP-ответа, chat-service дополнительно рассылает `message.edited` в WS комнату, чтобы клиент заменил moderated placeholder без перезагрузки.

Аватары и профили пользователей
- В HTTP и WS ответах `sender.avatar_url`, `chat.avatar_url`, `member.avatar_url`, `interlocutor.avatar_url` возвращаются как подписанные proxy-URL chat-service.
- Proxy принимает только нормализованные пути к аватару из `user-service` или `project-service` и валидирует HMAC-подпись URL.
- Для аватаров пользователя токен не нужен: доступ даётся по подписанному URL.
- Для project-avatar chat-service при наличии токена может пробросить `X-User-Id` в upstream, но сам внешний URL для клиента остаётся tokenless.
- Актуальные `display_name` / `avatar_url` подтягиваются из локального профиля пользователя, а не только из исторического snapshot'а сообщения.

Вложения в сообщениях
- В `multipart/form-data` можно отправлять:
  - `content` (optional),
  - `status` (optional),
  - `attributes` (optional, JSON-строка),
  - файлы (один или несколько частей с filename).
- Сообщение должно содержать либо `content`, либо хотя бы одно вложение.
- В ответах HTTP/WS у сообщения есть `attachments[]`:
  - `id`, `kind`, `file_name`, `url`, `content_type`, `size_bytes`, `sha256`.
- Для gRPC/Kafka совместимости метаданные вложений кодируются в `attributes` под техническим ключом (внутренний контракт `chat.attachments.v1`).

Безопасность вложений
- Сервер проверяет:
  - allow-list расширений и сигнатур,
  - запрет исполняемых/подозрительных форматов,
  - проверку PDF на активный контент,
  - проверку ZIP на zip-bomb/path traversal/symlink/nested archive.
- При переполнении storage-лимита сервис возвращает `507 Insufficient Storage`.

WebSocket события
- `message.created` - новое сообщение.
- `message.edited` - изменённое сообщение, включая позднюю замену safe-mode placeholder после завершения модерации.
- `message.created` / `message.edited` дополнительно несут `moderation_status` и `moderation_pending`, чтобы клиент мог снять placeholder без перечитывания чата.
- `viewer.safe_mode.updated` - сервер сигнализирует, что для текущего viewer изменился режим safe mode и историю нужно перечитать.
- `user.profile.updated` - обновление профиля участника в активной комнате; payload содержит `user_id`, `display_name`, `avatar_url`.

Примечание
- Сообщения, отправленные через gRPC PostMessage, также рассылаются в WS комнату чата.
- `user.profile.updated` отправляется только в активные WS комнаты, где этот пользователь реально присутствует.

Где смотреть
- HTTP server: ../../../chat-service/internal/adapters/http/server.go
- Attachments handler: ../../../chat-service/internal/adapters/http/attachments.go
- gRPC proto: ../../../chat-service/proto/chat/v1/chat.proto
