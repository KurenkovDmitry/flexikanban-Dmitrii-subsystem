# Project Service - архитектурные сущности

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [архитектура](architecture.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)


Зачем это нужно
- `architecture_layer` хранит справочник архитектурных слоёв и категорий.
- `architecture_entry` хранит выделенные фрагменты из задач, которые относятся к архитектуре.
- Эти данные нужны не как отдельная витрина ради витрины, а как backend-основание для рекомендаций, шаблонов и будущих подсказок по качеству проекта.


Текущее состояние
- В backend есть полный CRUD для слоёв архитектуры.
- В backend есть создание, чтение, обновление и удаление архитектурных записей по задачам.
- Архитектурные записи привязаны к задаче через `source_id`, а тип источника сейчас ограничен `task_description` и `task_comment`.
- Seed-слои включают типовые направления, в том числе `DWH`.
- Помимо `architecture_entry`, backend поддерживает `feature_store` как read-model вычисленных проектных сигналов.
- При создании шаблона проекта backend собирает архитектурные и derived-сигналы текущего проекта и кладёт их в `project_template.structure`.
- Аналогичное enrichment теперь есть и для `kanban_template` и `column_template`.
- Для проекта, доски и колонки есть backend endpoints рекомендаций шаблонов: шаблоны ранжируются по совпадению архитектурных слоёв, source type, feature signals и контексту сущности.
- Для board/column рекомендаций теперь есть и draft-сценарий: backend умеет ранжировать шаблоны до сохранения новой доски/колонки.
- Шаблоны проекта/доски/колонки теперь сохраняют не только сигналы, но и nested-структуру рабочих сущностей, чтобы recommendation flow возвращал полноценные заготовки.
- Для DWH появился отдельный backend слой: аналитический профиль проекта, quality hints и workflow bootstrap поверх обычных `kanban`/`columns`.
- В БД добавлены комментарии к архитектурным таблицам и индексам, чтобы в Adminer было понятно назначение полей.


Что уже работает на backend
- `GET /projects/architecture/layers`
- `POST /projects/architecture/layers`
- `PUT /projects/architecture/layers/{layerID}`
- `DELETE /projects/architecture/layers/{layerID}`
- `GET /projects/{id}/architecture/entries`
- `PUT /projects/{id}/architecture/entries/{entryID}`
- `DELETE /projects/{id}/architecture/entries/{entryID}`
- `GET /projects/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries`
- `POST /projects/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries`
- `POST /projects/templates/recommended`
- `GET /projects/{id}/templates/recommended`
- `POST /projects/{id}/boards/templates/recommended`
- `GET /projects/{id}/boards/{boardID}/templates/recommended`
- `POST /projects/{id}/boards/{boardID}/columns/templates/recommended`
- `GET /projects/{id}/boards/{boardID}/columns/{columnID}/templates/recommended`
- `GET /projects/{id}/dwh/insights`
- `GET /projects/{id}/dwh/quality-hints`
- `POST /projects/{id}/dwh/bootstrap`


Что пока не относится к фронту
- Backend уже умеет хранить и ранжировать архитектурные данные, даже если UI под это ещё не готов.
- `POST /projects/templates/recommended` позволяет ранжировать project templates для ещё не созданного проекта, без отдельного визуального сценария на фронте.
- `POST /projects/{id}/boards/templates/recommended` и `POST /projects/{id}/boards/{boardID}/columns/templates/recommended` делают то же самое для draft/new board и draft/new column.
- `GET /projects/{id}/templates/recommended`, `GET /projects/{id}/boards/{boardID}/templates/recommended` и `GET /projects/{id}/boards/{boardID}/columns/{columnID}/templates/recommended` остаются compare-mode для уже существующих сущностей.
- Архитектурные сигналы уже встраиваются в `project_template.structure`, `kanban_template.structure` и `column_template.structure`, а вместе с ними backend сохраняет nested-содержимое шаблонов (`boards`, `columns`, `tasks`, `group_key`).
- `feature_store` и seed-слои архитектуры, включая `DWH`, полностью серверные и не требуют изменений фронта.
- DWH quality hints и analytics-витрина уже отдаются как API и не требуют отдельного фронтового сценария, чтобы существовать как backend capability.
- Комментарии к таблицам, индексы и нормализация сигналов полностью серверные и не требуют изменений фронта.
- Таблица `task_note` пока не участвует в runtime-сценарии архитектуры. Она остаётся как резерв, но текущая реализация на неё не опирается.


Что именно сохраняется в шаблон
- `structure.architecture_layers` - нормализованный список архитектурных слоёв, найденных в проекте.
- `structure.architecture_source_types` - список типов источников, из которых эти архитектурные записи были выделены.
- `structure.project_architecture_layers` / `structure.project_architecture_source_types` - project-level сигналы для board/column templates.
- `structure.board_type` - тип доски для board/column template рекомендаций.
- `structure.boards[].columns[].tasks` - nested snapshot project template.
- `structure.columns[].tasks` - nested snapshot board template.
- `structure.tasks` и `structure.group_key` - nested snapshot column template.
- Стандартные seed/recommended templates также обновлены до nested-формата.
- `status` проекта продолжает храниться отдельно и не смешивается с архитектурными сигналами.


Как сейчас считается рекомендация шаблонов
- Для draft/new проекта backend ранжирует шаблоны по входному контексту (`title`, `comment`, `status`, `board_style`, `architecture_layers`, `architecture_source_types`) без существующего `project_id`.
- Для draft/new доски backend ранжирует board templates по `title`, `comment`, `status`, `board_style`, `personal_style`, `board_type` и project-level signals без сохранённого `boardID`.
- Для draft/new колонки backend ранжирует column templates по `title`, `comment`, `color`, `status`, `visible_for_roles` и проектно-досочному контексту без сохранённого `columnID`.
- Для уже существующей сущности backend читает runtime-контекст (`architecture_entry`, `feature_store`, status/style поля) и использует compare-mode endpoint'ы.
- Для `project_template` учитываются совпадения слоёв, source type и доменных сигналов из `feature_store`.
- Для `kanban_template` дополнительно учитываются `board_type`, ключи из `status`, `board_style` / `personal_style` и проектные сигналы.
- Для `column_template` дополнительно учитываются `board_type`, ключи из `status`, `color`, `visible_for_roles` и проектные сигналы.
- Все рекомендации ранжируются по score; в ответе возвращаются score и template data.
- DWH analytics используют эти же проектные сигналы, но уже не для ranking шаблонов, а для классификации проекта, оценки покрытия workflow и выдачи quality hints.


Ограничения текущей версии
- Нет автоматического извлечения архитектуры из текста задачи. Записи пока создаются только явным вызовом API.
- Нет отдельного websocket-сценария для архитектурных сущностей.
- Нет связки с moderation, quality rules или LLM-подсказками.
- Нет отдельного фронтового UX для просмотра архитектурных карт, деревьев или heatmap.
- Нет использования `task_note` как второго источника архитектурных записей.
- `feature_store` пока обновляется синхронно от mutation-path'ов сервиса, а не отдельным event-consumer/read-model pipeline.
- DWH analytics пока строятся на read-path из `feature_store` и текущих досок/колонок, без отдельной materialized view или отдельного DWH service.


Пути развития
- Добавить автоматическое извлечение архитектурных записей из описания и комментариев задачи после изменения задачи.
- Подключить `task_note` как дополнительный источник `architecture_entry`, если появится реальный UX заметок.
- Добавить derived-метрики по слоям: покрытие архитектуры, частота упоминаний, концентрация проблем по слоям.
- Добавить quality hints: например, если в проекте много backend/security записей, но шаблон не содержит релевантных практик или колонок.
- Добавить websocket события по изменению архитектурных записей, если фронту понадобится live-update.
- Добавить фоновую переоценку рекомендованных шаблонов после обновления архитектурных записей.
- Развить `feature_store` до более широкого проектного профиля: похожие проекты, ranking шаблонов, аналитические срезы.
- При необходимости вынести пересчёт `feature_store` в отдельный event-driven pipeline, если объём данных вырастет.
- Для DWH можно дальше добавить отдельные rule-sets по качеству: lineage gaps, freshness SLA, missing QA gates, release-to-observe drift.


Где смотреть в коде
- HTTP handlers: ../../../project-service-main/internal/adapters/http/architecture_handlers.go
- Architecture use case: ../../../project-service-main/internal/app/architecture_usecase.go
- Recommendation logic: ../../../project-service-main/internal/app/project_template_recommendations.go
- Board recommendations: ../../../project-service-main/internal/app/board_template_recommendations.go
- Column recommendations: ../../../project-service-main/internal/app/column_template_recommendations.go
- Feature store: ../../../project-service-main/internal/adapters/db/feature_store_repository.go
- DWH use case: ../../../project-service-main/internal/app/dwh_usecase.go
- Architecture repository: ../../../project-service-main/internal/adapters/db/architecture_repository.go
- SQL migration с комментариями и индексами: ../../../project-service-main/migrations/000017_schema_comments_and_architecture_indexes.up.sql
- SQL migration с seed-слоями и feature-store развитием: ../../../project-service-main/migrations/000018_feature_store_and_architecture_seeds.up.sql
