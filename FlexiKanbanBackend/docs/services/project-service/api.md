# Project Service - HTTP API

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [архитектура](architecture.md) | [user-sync](user-sync.md) | [storage](storage.md)


Базовые правила
- Внешние вызовы должны передавать `Authorization: Bearer <access-token user-service>`.
- `user_id` в query/body не используется для аутентификации и считается legacy-форматом.
- `X-User-Id` разрешён только во внутренних доверенных вызовах с `X-Internal-Token`.
- Ошибки домена маппятся в HTTP статусы: 400/403/404/409/413/415/500.
- Swagger UI доступен по /swagger/*.
- В ответах проектов присутствует статистика: overdue_tasks, overdue_tasks_with_subprojects, due_soon_tasks, due_soon_tasks_with_subprojects.
- При включённом `safe_mode` в JWT сервис подставляет moderated-поля (`*_moderated`) в `title/comment/description` при чтении.

Маршруты проектов
- GET /projects?user_id=... - список проектов пользователя.
- POST /projects - создание проекта.
- PUT /projects/reorder - переупорядочить проекты.
- GET /projects/{id}?user_id=... - получить проект (включая файлы).
- PUT /projects/{id} - обновить проект.
- DELETE /projects/{id}?user_id=... - мягкое удаление.
- POST /projects/{id}/avatar?user_id=... - загрузить аватар проекта (multipart/form-data, file).
- GET /projects/{id}/avatar?user_id=... - получить аватар проекта.
- DELETE /projects/{id}/avatar?user_id=... - удалить аватар проекта.

Маршруты архитектуры
- GET /projects/architecture/layers - список архитектурных слоёв.
- POST /projects/architecture/layers - создать архитектурный слой.
- PUT /projects/architecture/layers/{layerID} - обновить архитектурный слой.
- DELETE /projects/architecture/layers/{layerID} - удалить архитектурный слой.
- GET /projects/{id}/architecture/entries?user_id=...&task_id=...&layer_id=...&source_type=... - список архитектурных записей проекта.
- PUT /projects/{id}/architecture/entries/{entryID} - обновить архитектурную запись.
- DELETE /projects/{id}/architecture/entries/{entryID}?user_id=... - удалить архитектурную запись.
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries?user_id=... - список архитектурных записей конкретной задачи.
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/architecture/entries - создать архитектурную запись по задаче.
- POST /projects/templates/recommended - рекомендации project templates для draft/new project без необходимости иметь существующий project_id.
- GET /projects/{id}/templates/recommended?limit=... - рекомендации project templates по уже существующему проекту (compare-mode).
- POST /projects/{id}/boards/templates/recommended - рекомендации board templates для draft/new board без необходимости иметь существующий `boardID`.
- POST /projects/{id}/boards/{boardID}/columns/templates/recommended - рекомендации column templates для draft/new column без необходимости иметь существующий `columnID`.
- GET /projects/{id}/dwh/insights - server-side DWH analytics, workflow coverage и quality hints.
- GET /projects/{id}/dwh/quality-hints - server-side список quality hints для DWH-проекта.
- POST /projects/{id}/dwh/bootstrap - идемпотентный bootstrap DWH workflow; пустой body использует детектированный профиль, `{"force": true}` разрешает bootstrap принудительно.

Маршруты приглашений
- POST /projects/{id}/invitations - пригласить пользователя в root-проект по email и при необходимости сразу включить выбранные или все вложенные подпроекты.
- POST /projects/invitations/confirm - подтвердить приглашение по token.

Маршруты WebSocket
- POST /projects/{id}/ws/token - получить WS токен проекта.
- GET /projects/{id}/ws?token=... - WS поток событий проекта.
- POST /projects/{id}/boards/{boardID}/ws/token - получить WS токен доски.
- GET /projects/{id}/boards/{boardID}/ws?token=... - WS поток событий доски.

Маршруты чатов
- POST /projects/{id}/chats - ручное создание связки чата; для обычных project/board/task чатов обычно не нужен.
- GET /projects/{id}/chats?user_id=...&board_id=...&task_id=... - список чатов для scope; если стандартный scope-чат отсутствует, сервис создаст его на первом обращении.
- POST /projects/{id}/chats/{chatID}/token - получить chat-token для уже материализованного чата в chat-service.
- POST /projects/internal/chats/token/validate - внутренний validate для chat-service.
- GET /chats/user/recent - server-side список recent global DM по Bearer access token; `chat token` не требуется, элементы сортируются по последней активности, одинаковый `user_id` не дублируется, при отсутствии чатов возвращается пустой `items`.
- GET /projects/{id}/user-chats/interlocutors?query=...&limit=... - поиск участников проекта для direct user chat.
- POST /projects/{id}/user-chats/direct - создать или переиспользовать direct user chat внутри проекта.
- GET /projects/{id}/user-chats/self-invite - получить self-invite link и QR payload для direct user chat.
- POST /projects/{id}/user-chats/invitations/resolve - открыть direct user chat по invite payload.

Recent global DM (GET /chats/user/recent)
- Авторизация: только `Authorization: Bearer <access-token user-service>`.
- `X-Chat-Token` не нужен и не используется.
- Ответ: `{ "items": [...] }`, где каждый элемент описывает одного собеседника существующего global DM-чата.
- Сортировка: по последней активности/последнему сообщению по убыванию.
- Дедупликация: один и тот же собеседник (`user_id`) возвращается только один раз, даже если в данных есть дубли.
- Пустое состояние: если global DM-чатов ещё нет, endpoint возвращает `200 OK` и пустой массив `items`, а не `404`.

Маршруты досок (листы проекта)
- GET /projects/{id}/boards?user_id=... - список досок проекта.
- POST /projects/{id}/boards - создать доску (можно с `template_id`; если шаблон содержит `columns[].tasks`, backend разворачивает их при создании).
- PUT /projects/{id}/boards/reorder - переупорядочить доски проекта.
- GET /projects/{id}/boards/{boardID}?user_id=... - получить доску.
- PUT /projects/{id}/boards/{boardID} - обновить доску.
- DELETE /projects/{id}/boards/{boardID}?user_id=... - удалить доску (soft).

Маршруты колонок
- GET /projects/{id}/boards/{boardID}/columns?user_id=...&group_key=... - список колонок доски.
- POST /projects/{id}/boards/{boardID}/columns - создать колонку (можно с `template_id`; если шаблон содержит `tasks`, backend создаёт их вместе с колонкой).
- PUT /projects/{id}/boards/{boardID}/columns/reorder - переупорядочить колонки.
- GET /projects/{id}/boards/{boardID}/columns/{columnID}?user_id=... - получить колонку.
- PUT /projects/{id}/boards/{boardID}/columns/{columnID} - обновить колонку.
- DELETE /projects/{id}/boards/{boardID}/columns/{columnID}?user_id=... - удалить колонку (soft).
- POST /projects/{id}/boards/{boardID}/columns/{columnID}/duplicate - создать копию колонки.

Маршруты задач
- POST /projects/{id}/boards/{boardID}/tasks/search - поиск задач (POST с фильтрами).
- POST /projects/{id}/boards/{boardID}/tasks - создать задачу.
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}?user_id=... - получить задачу подробно.
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis?include_subtasks=...&task_ids=... - получить Kano/MoSCoW анализ (по задаче или scope).
- PUT /projects/{id}/boards/{boardID}/tasks/{taskID} - обновить задачу.
- PUT /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis - сохранить Kano/MoSCoW анализ (по задаче или scope).
- DELETE /projects/{id}/boards/{boardID}/tasks/{taskID}?user_id=... - удалить задачу (soft).
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/move - переместить/переупорядочить задачу.
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/subproject - создать под‑проект и связать с задачей.

Создание проекта (POST /projects)
- body: user_id, title, template_id?, comment?, board_style?, favorite?, visible_for_roles?, task_reminder_frequency?, task_reminder_next_send?
- если указан `template_id` и шаблон содержит `boards[].columns[].tasks`, backend создаёт всю вложенную иерархию вместе с проектом
- ответ: Project

Обновление проекта (PUT /projects/{id})
- body: user_id + хотя бы одно поле для обновления (включая favorite, visible_for_roles)
- ответ: Project

Переупорядочивание (PUT /projects/reorder)
- body: user_id, project_ids (уникальный список UUID)
- ответ: 204 No Content

Создание доски (POST /projects/{id}/boards)
- body: user_id, title (обязателен без template_id), template_id?, comment?, board_style?, personal_style?, status?, parent_id?, board_type?
- при `template_id` backend может взять поля из шаблона и дополнительно развернуть вложенные `columns[].tasks`
- ответ: Board

Создание колонки (POST /projects/{id}/boards/{boardID}/columns)
- body: user_id, title (обязателен без template_id), template_id?, comment?, color?, status?, visible_for_roles?, group_key?
- при `template_id` backend может взять `group_key` из шаблона и дополнительно развернуть вложенные `tasks`
- ответ: Column

Переупорядочивание колонок (PUT /projects/{id}/boards/{boardID}/columns/reorder)
- body: user_id, column_ids (уникальный список UUID), group_key?
- ответ: 204 No Content

Создание задачи (POST /projects/{id}/boards/{boardID}/tasks)
- body: user_id, column_id, title, description?, comment?, priority?, sprint?, difficulty?, color_indication?, visible_for_roles?, parent_task_ids?, sub_project_id?, start_date?, end_date?, status?, style?, assignees?, reviewers?, links?, favorite?, done?
- ответ: Task

Поиск задач (POST /projects/{id}/boards/{boardID}/tasks/search)
- body: user_id, mode? (level|deep), query?, column_id?, column_ids?, priority?, sprint_id?, assignee_id?, reviewer_id?, favorite?, done?, limit?, offset?
- ответ: {tasks, total} (в режиме deep задачи содержат path с цепочкой переходов)
- в режиме `deep` backend пропускает недоступные вложенные подпроекты и продолжает поиск по доступным доскам/задачам, вместо возврата 500 из-за скрытой ветки дерева

Перемещение задачи (POST /projects/{id}/boards/{boardID}/tasks/{taskID}/move)
- body: user_id, to_column_id, ordered_ids? (полный порядок в колонке) или position?
- ответ: 204 No Content

Обновление задачи (PUT /projects/{id}/boards/{boardID}/tasks/{taskID})
- body: user_id + изменяемые поля, включая start_date?/end_date?/sub_project_id?
- ответ: Task
- Если update падает внутренне, HTTP 500 снаружи остаётся generic, но серверный лог теперь сохраняет исходный `err` и этап сбоя (`persist task update`, `reload task after update`, `apply auto-done...`), чтобы быстрее находить SQL/schema-причину.

Анализ задачи Kano/MoSCoW
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis
  - query:
    - include_subtasks=true|false - рекурсивно добавляет подзадачи (по `parent_task_ids`).
    - task_ids=<uuid1>,<uuid2> - доп. задачи в scope (можно передавать и повторяющимися query-параметрами).
  - ответ: `TaskAnalysisReport` с:
    - `scope_task_ids` - задачи, по которым собран анализ.
    - `tasks[]` - срез по каждой задаче (`kano`, `moscow`).
    - `kano_summary`, `moscow_summary` - агрегированная дистрибуция статусов и рейтинг.
- PUT /projects/{id}/boards/{boardID}/tasks/{taskID}/analysis
  - body:
```json
{
  "include_subtasks": true,
  "task_ids": ["2a13e9d8-6f25-4602-a727-2fa2e7f3ca14"],
  "kano": {
    "status": "performance",
    "rating": 8,
    "comment": "Ключевая ценность для weekly use"
  },
  "moscow": {
    "status": "must_have",
    "rating": 9,
    "comment": "Обязательная часть релиза"
  }
}
```
  - Принятые `kano.status` (канонично): `must_be`, `performance`, `attractive`, `indifferent`, `reverse`, `questionable`.
  - Принятые `moscow.status` (канонично): `must_have`, `should_have`, `could_have`, `wont_have`.
  - `rating`: целое число `0..100`.
  - Если указан scope (через `task_ids`/`include_subtasks`), запись применится ко всем задачам scope.
  - данные пишутся в отдельные таблицы: `kano_task*`, `moscow_task*`.
  - ответ: обновлённый `TaskAnalysisReport`.

Создание под‑проекта (POST /projects/{id}/boards/{boardID}/tasks/{taskID}/subproject)
- body: user_id, title?, comment?, board_style?, visible_for_roles?
- ответ: Project (созданный под‑проект)

Переупорядочивание досок (PUT /projects/{id}/boards/reorder)
- body: user_id, board_ids (уникальный список UUID)
- ответ: 204 No Content

Файлы проекта
- GET /projects/{id}/files?user_id=... - список файлов проекта
- POST /projects/{id}/files?user_id=... - загрузка файла
- GET /projects/files/{fileID}?user_id=... - скачивание файла
- DELETE /projects/files/{fileID}?user_id=... - удаление файла

Файлы доски
- GET /projects/{id}/boards/{boardID}/files?user_id=... - список файлов доски
- POST /projects/{id}/boards/{boardID}/files?user_id=... - загрузка файла
- GET /projects/boards/files/{fileID}?user_id=... - скачивание файла
- DELETE /projects/boards/files/{fileID}?user_id=... - удаление файла

Файлы задач
- GET /projects/{id}/boards/{boardID}/tasks/{taskID}/files?user_id=... - список файлов задачи
- POST /projects/{id}/boards/{boardID}/tasks/{taskID}/files?user_id=... - загрузка файла
- GET /projects/boards/tasks/files/{fileID}?user_id=... - скачивание файла
- DELETE /projects/boards/tasks/files/{fileID}?user_id=... - удаление файла

Шаблоны досок
- POST /projects/{id}/boards/{boardID}/templates - создать шаблон из доски
- GET /projects/boards/templates?user_id=... - список доступных шаблонов
- GET /projects/boards/templates/{templateID}?user_id=... - получить шаблон
- DELETE /projects/boards/templates/{templateID}?user_id=... - удалить шаблон
- GET /projects/{id}/boards/{boardID}/templates/recommended?limit=... - рекомендации board templates по типу доски, статусам и сигналам проекта
- POST /projects/{id}/boards/templates/recommended - рекомендации board templates для draft/new board по текущим полям формы без сохранённой доски
- Шаблон доски, созданный из живой доски, сохраняет вложенные `columns[].tasks`; при применении `template_id` эта структура разворачивается автоматически

Шаблоны колонок
- POST /projects/{id}/boards/{boardID}/columns/{columnID}/templates - создать шаблон из колонки
- GET /projects/boards/columns/templates?user_id=... - список доступных шаблонов
- GET /projects/boards/columns/templates/{templateID}?user_id=... - получить шаблон
- DELETE /projects/boards/columns/templates/{templateID}?user_id=... - удалить шаблон
- GET /projects/{id}/boards/{boardID}/columns/{columnID}/templates/recommended?limit=... - рекомендации column templates по контексту колонки, доски и проекта
- POST /projects/{id}/boards/{boardID}/columns/templates/recommended - рекомендации column templates для draft/new column по текущим полям формы без сохранённой колонки
- Шаблон колонки, созданный из живой колонки, сохраняет вложенные `tasks` и `group_key`; при применении `template_id` эта структура разворачивается автоматически

Архитектурные записи
- Слой архитектуры задаётся отдельно и переиспользуется между проектами.
- Архитектурная запись создаётся на уровне задачи и хранит `layer_id`, `source_type`, `excerpt`, `comment`.
- Сейчас допустимые `source_type`: `task_description`, `task_comment`.
- Seed-слои backend включают типовые категории, в том числе `DWH`.
- Текущая реализация backend-first: данные уже можно сохранять и использовать для рекомендаций, даже если отдельный UI под архитектуру ещё не готов.
- Рекомендации шаблонов используют не только `architecture_entry`, но и `feature_store` с derived-сигналами проекта.
- DWH endpoints используют эти же сигналы для quality hints, аналитического профиля и bootstrap workflow.
- Подробности по текущему состоянию и roadmap: [architecture.md](architecture.md)

Примечания по шаблонам и рекомендациям
- `POST /projects/templates/recommended` работает для draft/new project без существующего `project_id`.
- `POST /projects/{id}/boards/templates/recommended` работает для draft/new board без существующего `boardID`.
- `POST /projects/{id}/boards/{boardID}/columns/templates/recommended` работает для draft/new column без существующего `columnID`.
- При создании шаблона из проекта backend сохраняет вложенные `boards[].columns[].tasks`.
- При применении project `template_id` backend создаёт полную иерархию проекта, досок, колонок и задач.

Примечания по колонкам
- group_key задаёт независимые порядки колонок (например, для разных представлений/субкатегорий).
- status поддерживает ключи: wip_limit, soft_limit, hard_limit, collapsed, locked, auto_archive, is_done, is_backlog.
- color обязателен, если не используется template_id.

Примечания по задачам
- Поиск реализован на стороне сервиса: поддерживает неточное совпадение, ошибочную раскладку, смешанную раскладку и опечатки внутри слов.
- Поиск учитывает не только `title/comment/description`, но и `priority`, `difficulty`, `color`, `sprint`, `status`, `style`, `assignees`, `reviewers`, `links`, `visible_for_roles`.
- В `deep`-режиме поиск дополнительно учитывает breadcrumb-path проекта/доски и сортирует результаты по релевантности.
- Порядок задач в колонке хранится в status.order.
- Доп. поля задачи хранятся в status (например: favorite, done, assignees, reviewers, links, style).
- parent_task_ids - зависимости (задача не может быть отмечена done, пока зависимости не выполнены).
- Kano/MoSCoW анализ хранится отдельно в `kano_*` и `moscow_*` таблицах, не в `kanban_task.status`.
- sub_project_id - ссылка на под‑проект задачи (в режиме deep путь до задачи возвращается в path).
- path - цепочка переходов (kind: project|board|task) для навигации в deep‑поиске.
- start_date/end_date - плановое окно задачи, используется для просрочек и срочных задач.
- start_date/end_date передаются в RFC3339 (например "2026-02-04T10:00:00Z").
- alerts - предупреждения (например, задача выходит за пределы спринта родительской задачи).

Настройки времени уведомления
- project.task_reminder_frequency - базовое значение (duration строка, например "24h" или "90m").
- board.status.notify_before - настройка для доски (duration строка или число минут).
- columns.status.notify_before - настройка для колонки (duration строка или число минут).
- tasks.status.notify_before - настройка для задачи (duration строка или число минут).
- По умолчанию: колонка берёт значение из проекта, задача - из колонки; если у задачи нет колонки, используется настройка доски или проекта.

Загрузка файлов (POST /projects/{id}/files)
- multipart/form-data, поле file (только один файл)
- Максимум: 20 MiB, формат: jpg/jpeg/png/heic/heif/pdf/svg/zip
- Файл хранится с gzip‑сжатием, при выдаче распаковывается на лету

Аватар проекта
- POST /projects/{id}/avatar?user_id=... - multipart/form-data, поле file.
- GET /projects/{id}/avatar?user_id=... - потоковый ответ image/*.
- DELETE /projects/{id}/avatar?user_id=... - удалить аватар.

Приглашения
- Приглашение создаётся по email и отправляется через Kafka (schema registry).
- Подтверждение приглашения активирует доступ ко всему сохранённому scope проектов для invitee.
- POST /projects/{id}/invitations: body {user_id, email, access_rights?, project_ids?, include_all_nested_projects?}.
- `project_ids` - опциональный список UUID root и/или вложенных подпроектов, которые нужно включить в invite; root из path всё равно считается основной точкой входа и будет добавлен автоматически.
- `include_all_nested_projects=true` - вместо частичного списка включает весь доступный вложенный scope под root-проектом.
- POST /projects/invitations/confirm: body {user_id, token}.
- Ответ confirm по-прежнему возвращает root-проект из path invite, даже если токен одновременно активировал несколько вложенных проектов.

WebSocket и chat-token
- WS токен короткоживущий и scope‑зависимый (project/board).
- Стандартный сценарий для chat-service:
  - сначала `GET /projects/{id}/chats` для нужного scope;
  - без query-параметров создаётся/возвращается project chat;
  - с `board_id` создаётся/возвращается board chat;
  - с `board_id + task_id` создаётся/возвращается task chat.
- Для стандартных scope-чатов `chat_id` детерминированный:
  - project -> `project_id`
  - kanban -> `board_id`
  - task -> `task_id`
- `POST /projects/{id}/chats/{chatID}/token` для стандартных project/board/task scope тоже умеет лениво материализовать чат, если `chat_id` совпадает с ID соответствующей сущности; после этого выдаёт краткоживущий token.
- Chat-token проверяется внутренним validate endpoint.
- Validate endpoint требует X-Internal-Token.
- Валидация chat-token возвращает `safe_mode`, чтобы chat-service включал выдачу цензурного контента.
- Повторное создание одного и того же project/board/task чата защищено двойной проверкой scope, advisory lock в Postgres и частичными уникальными индексами на `chat_link`.
- Для direct user chat внутри проекта `chat_id` детерминируется из `project_id + pair(user_a,user_b)`, поэтому у одной пары участников в рамках проекта не возникает дублей.
- `GET /projects/{id}/user-chats/self-invite` возвращает link/QR payload для сценария открытия direct user chat из внешнего канала.
- Base URL invite-ссылки настраивается через `PROJECT_USER_CHAT_INVITE_BASE_URL`; если он не задан, backend возвращает относительный путь `/friends/invite`.

DWH workflow
- `GET /projects/{id}/dwh/insights` возвращает `detected`, `detection_score`, сигналы `architecture_layers/derived_signals`, покрытие DWH workflow, отсутствующие стадии и `quality_hints`.
- `GET /projects/{id}/dwh/quality-hints` возвращает только hints, если нужен облегчённый read-path.
- `POST /projects/{id}/dwh/bootstrap` создаёт или дополняет стандартный DWH workflow:
  - `DWH Sources & Contracts`
  - `DWH Ingestion`
  - `DWH Transform & Modeling`
  - `DWH Quality & Observability`
  - `DWH Release & Support`
- Bootstrap не плодит дубликаты: существующие DWH boards/columns переиспользуются, а недостающие workflow-ключи в `status` добираются сервером.
- В ответе bootstrap есть `project_status_applied`: он показывает, удалось ли серверу ещё и записать DWH-профиль в `project_status`.
- Для DWH workflow board status получает `workflow=dwh_pipeline`, `domain_profile=dwh`, `dwh_stage=<stage>`.
- Для DWH workflow column status получает `workflow=dwh_pipeline`, `dwh_phase=<phase>`, а backlog/done колонки дополнительно отмечаются `is_backlog` и `is_done`.

Источники
- HTTP handlers: ../../../project-service-main/internal/adapters/http/handlers.go
- Валидации: ../../../project-service-main/internal/app/file_validation.go
- Ошибки домена: ../../../project-service-main/internal/domain/errors.go
