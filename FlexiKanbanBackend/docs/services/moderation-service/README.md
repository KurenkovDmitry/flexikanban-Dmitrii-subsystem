# Moderation Service (moderation-service)

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Moderation Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [pipeline](pipeline.md)

Коротко
- Сервис модерации текста и файлов (тексты/изображения).
- Работает как HTTP API и как Kafka pipeline с отдельными project/chat topics.
- Блокирует уверенно бранные/некорректные слова необратимой маской.
- Неуверенные случаи отмечает предупреждением и возвращает `hidden_text` для UX‑согласия.
- Для изображений поддерживает exact match по `sha256:<hex>` и near-match по `dhash:<hex>`.
- В image-result возвращает `clean|warning|blocked`, similarity и `needs_blur` в pipeline-событиях.
- Самостоятельно обучается через репорты пользователей: несколько разных жалоб -> авто‑бан.
- Админские ручки для прямого добавления терминов/хэшей.
- User-facing HTTP endpoint-ы требуют Bearer access token `user-service`.
- Репорты принимаются только от владельца токена: `user_id` в body должен совпадать с пользователем из SSO.
- Хранение: MongoDB (NoSQL, коллекции + индексы).
- Поддерживает `end_of_day` пересмотр уже сохранённых полей при изменении лексикона.

Что читать дальше
- [Техническая часть](technical.md)
- [Бизнесовая часть](business.md)
- [HTTP API и форматы](api.md)
- [Данные и коллекции](data.md)
- [Kafka pipeline + EOD](pipeline.md)

Полезные исходники
- Основной запуск: ../../../moderation-service/cmd/moderation-service/main.go
- HTTP handlers: ../../../moderation-service/internal/adapters/http/handlers.go
- Логика модерации: ../../../moderation-service/internal/app/moderation.go
- Kafka pipeline: ../../../moderation-service/internal/app/pipeline.go
- Лексикон/нормализация: ../../../moderation-service/internal/app/lexicon.go
- Репозиторий MongoDB: ../../../moderation-service/internal/adapters/db/repository.go
- Kafka adapter: ../../../moderation-service/internal/adapters/kafka/queue.go
- Конфиг: ../../../moderation-service/internal/infra/config.go
