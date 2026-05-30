# Project Service - данные и БД

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [архитектура](architecture.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)


Ключевые таблицы
- project - сущность проекта, логическое удаление через is_deleted.
- project_status - отдельный JSON статус проекта, например active/closed/archive и другие server-side признаки жизненного цикла.
- feature_store - read-model производных признаков проекта для рекомендаций, похожих сценариев и будущей аналитики.
- project.visible_for_roles - список ролей, которым доступен проект (text[]).
- project.is_favorite - признак избранного проекта (boolean).
- project.avatar_path / project.avatar_file_type - путь и mime‑тип аватара проекта.
- project_position - порядок проектов (JSON с ключом order).
- project_file - метаданные файлов проекта.
- kanban - доски/листы проекта.
- columns - колонки канбан‑листов (цвет, позиция, лимиты, доступ по ролям).
- project_template - шаблоны проектов.
- kanban_template - шаблоны досок.
- column_template - шаблоны колонок.
- kanban_task - задачи досок (контент, статус, приоритет, спринт).
- kanban_task.sub_project_id - ссылка на под‑проект задачи (если задача раскрывается в отдельный проект).
- kanban_task_column - привязка задачи к колонке.
- kanban_task_time - плановые даты задач (start_date/end_date).
- architecture_layer - справочник архитектурных слоёв и категорий.
- architecture_entry - архитектурные выдержки из задач, используемые для рекомендаций шаблонов и будущих quality hints.
- architecture_layer содержит seed-значения для типовых категорий, включая `DWH`.
- task_note - резервная таблица заметок по задачам; в текущем runtime-сценарии архитектуры почти не используется.
- kano_task / kano_task_status / kano_task_rating / kano_task_column - отдельный контур Kano-анализа задач.
- moscow_task / moscow_task_status / moscow_task_rating / moscow_task_column - отдельный контур MoSCoW-анализа задач.
- kanban_task_files - файлы задачи.
- kanban_file - файлы, прикреплённые к доскам.
- invitation - приглашения пользователей в проекты (access_rights, is_active).
- invitation_token - токены подтверждения приглашений (token, created_at, confirmed_at, expires_at, target_project_ids для multi-project scope).
- chat_link - связи чатов с проектом/доской/задачей; для стандартных project/kanban/task scope поддерживается уникальность по scope.
- global_user_chat_link - связи site-wide direct user chats вне проектного контекста; хранит детерминированную пару участников и `chat_id` глобального DM.
- project_chat_postgres / kanban_chat_postgres / task_chat_postgres / user_chat_postgres - метаданные чатов и recent_messages.
- chat_data_mapping - связь внешнего chat id с записью в Postgres и статус синхронизации.
- users - локальная копия пользователя (для user sync), включая `enabled`, `locked`, `safe_mode`, `technical_newsletter_subscribed`.
- schema_migrations - служебная таблица для автоприменения SQL‑миграций.

Где смотреть
- SQL схема: ../../../project-service-main/docs/db.txt
- Репозиторий Postgres: ../../../project-service-main/internal/adapters/db/project_repository.go
- Доменная модель: ../../../project-service-main/internal/domain/project.go

Особенности
- Список проектов сортируется по project_position.position->>'order', затем по title.
- project_status хранится отдельно от `project`, чтобы можно было развивать lifecycle проекта без раздувания основной таблицы; при этом поле уже участвует в runtime-сценариях и feature extraction.
- Для DWH bootstrap в `project_status` дополнительно могут появляться `domain_profile=dwh`, `workflow_profile=dwh_pipeline`, `workflow_bootstrap_version`, `workflow_bootstrapped_at`.
- Список досок сортируется по status->>'order', затем по title.
- Список колонок сортируется по columns.position->>group_key (по умолчанию key = default).
- Для досок допускается хранение типа и доп. статусов в JSON поле status.
- Для колонок лимиты и поведение хранятся в columns.status (например wip_limit, soft_limit, hard_limit, collapsed).
- Для задач доп. статусы и порядок хранятся в kanban_task.status (order, favorite, done, assignees и т.д.).
- Зависимости задач хранятся в kanban_task.parent_tasks_id (цепочки выполнения).
- Kano/MoSCoW анализ не смешивается с `kanban_task.status`: категории/рейтинги хранятся в отдельных `kano_*` / `moscow_*` таблицах.
- Для группового анализа endpoint может применить значение к scope задач (корень + task_ids + подзадачи), после чего выдаётся агрегированная сводка.
- Если kanban_task.sub_project_id задан, задача может иметь собственные доски в отдельном проекте.
- `architecture_entry` сейчас ссылается на задачу через `source_id`; отдельно хранится `source_type`, чтобы дальше можно было подключить и другие источники.
- При создании `project_template`, `kanban_template` и `column_template` backend может сохранять в `structure` сигналы проекта и потом использовать их в recommendation-endpoints.
- Начиная с seed-миграции `000019`, в `project_template`, `kanban_template` и `column_template` есть и глобальные стандартные шаблоны FlexiKanban с системным `author_id` и `who_can_use = NULL`.
- Стандартные шаблоны включают общий delivery-набор, discovery/support-сценарии и DWH-профиль; они участвуют и в обычном list/get, и в recommendation-layer.
- `feature_store` хранит не сырые Kafka-события, а вычисленные признаки: `board_count`, `task_count`, `done/open_task_count`, `member_count`, `board_types`, `project_state`, `project_status_keys`, `architecture_layers`, `architecture_source_types`, `derived_domain_signals`.
- `feature_store` обновляется после мутаций проекта, доски, задачи, архитектурной записи и подтверждения инвайта; для multi-project invite синхронизация идёт по каждому активированному project_id из token scope.
- DWH analytics и quality hints читают `feature_store`, а покрытие DWH workflow достраивают по живым `kanban` и `columns`.
- DWH bootstrap создаёт обычные записи в `kanban` и `columns`, не отдельные спец-таблицы; отличия задаются через JSON `status`.
- Для `architecture_entry` добавлены отдельные индексы под выборки по задаче и слою.
- Файлы привязываются к проекту и фильтруются по user_id на уровне запросов.
- Проверка доступа к проекту выполняется через SQL функцию project_has_access(project_id, user_id), которая учитывает владельца и активные приглашения.
- Таблица `users` используется не только для access/safe-mode, но и для upstream-фильтрации reminder-кандидатов: в notification stream попадают только `enabled = true`, `locked = false`, `technical_newsletter_subscribed = true`.
- Для стандартного ленивого сценария `chat_id` у project/kanban/task чатов совпадает с ID сущности (`project_id`, `board_id`, `task_id`).
- Для direct user chats внутри проекта `chat_id` детерминируется из `project_id` и пары участников, чтобы переиспользовать один и тот же чат.
- Для global DM `chat_id` тоже детерминируется по паре пользователей, а список `GET /chats/user/recent` строится из `global_user_chat_link` и `user_chat_postgres.recent_messages`.
- Если в `user_chat_postgres.recent_messages` ещё нет сообщений, recent-порядок для global DM падает обратно на `created_at` из `global_user_chat_link`.
- Recent global DM список дедуплицируется по собеседнику (`user_id`), чтобы один и тот же пользователь не попадал в выдачу несколько раз.
- На `chat_link` есть частичные уникальные индексы для project/board/task scope; конкурентный первый запрос дополнительно сериализуется advisory lock'ом.
- Таблицы *_chat_postgres наполняются через chat sync (Kafka или mock режим).

По архитектурным данным
- Подробное состояние, backend-only часть и пути развития описаны в [architecture.md](architecture.md).
