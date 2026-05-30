# Руководство пользователя админ-панели FlexiKanban

[← Вернуться к README](../README.md)

## Содержание
- [Назначение](#назначение)
- [Подготовка окружения](#подготовка-окружения)
- [Запуск](#запуск)
- [Разделы панели](#разделы-панели)
- [Docs Hub и новая структура документации](#docs-hub-и-новая-структура-документации)
- [Логика папок в Docs Hub](#логика-папок-в-docs-hub)
- [Частые проблемы](#частые-проблемы)

## Назначение
Админ-панель предназначена для сопровождения текущего среза backend-стека FlexiKanban:

- блок работы с пользователем (`user-service`);
- блок отправки email-уведомлений (`email-service`, `email-sender`);
- основной блок проекта и чатов (`project-service`, `chat-service`);
- инфраструктурные сервисы (`user-service-db`, `project-service-db`, `notification-service-db`, `moderation-service-db`, `kafka`, `kafka-sync`, `kafka-chat`);
- доступ к БД через `Adminer`.

`notification-service` и `moderation-service` включены в текущий срез.

## Подготовка окружения
Минимальные переменные окружения:

```bash
export ADMIN_PANEL_PASSWORD="<длинный_пароль_>=16"
export API_KEYS_ADMIN_TOKEN="<токен_>=16"
export API_KEYS_VIEW_TOKEN="<токен_чтения_>=16"   # опционально
export ADMINER_ACCESS_TOKEN="<токен_adminer>"      # опционально
export USER_SERVICE_BASE_URL="http://user-service:8080"
export EMAIL_SERVICE_BASE_URL="http://email-service:8081"
export PROJECT_SERVICE_BASE_URL="http://project-service:8082"
export PROJECT_AUTH_INTERNAL_TOKEN="<internal_token_project_service>"
export USER_INTERNAL_API_TOKEN="<internal_token_user_service>"
export USER_INTERNAL_ADMIN_ROLE_TOKEN="<admin_role_token_user_service>"
export ADMIN_PANEL_REQUEST_SIGNING_SECRET="<общий_hmac_секрет_admin_rest>"
export ADMIN_PANEL_OWNER_EMAIL="flexikanban@gmail.com"
export ADMIN_PANEL_OWNER_ALLOWED_IPS="95.174.95.196"
export ADMIN_PANEL_ENFORCE_OWNER_IP_ALLOWLIST="false"  # по умолчанию false
export ADMIN_PANEL_STATE_DSN="postgres://admin_panel:***@admin-panel-db:5432/admin_panel?sslmode=disable"
export NOTIFICATION_SERVICE_BASE="http://notification-service:8088"
export NOTIFICATION_ADMIN_TOKEN="<токен_уведомлений>"
export MODERATION_SERVICE_BASE="http://moderation-service:8087"
export MODERATION_ADMIN_API_KEY="<токен_модерации>"
export MODERATION_EOD_HOUR="23"
export MODERATION_EOD_MINUTE="0"
export SWAGGER_NOTIFICATION_SPEC="http://notification-service:8088/openapi.json"
```

`PROJECT_AUTH_INTERNAL_TOKEN` нужен для `user-access insights` (доверенный серверный вызов в `project-service`).
`ADMIN_PANEL_REQUEST_SIGNING_SECRET` должен быть одинаковым в `admin-panel`, `user-service`, `project-service`, `notification-service` и `moderation-service`: downstream admin REST endpoint-ы проверяют HMAC-заголовки `X-Admin-Panel-*` и без этого секрета возвращают 503.
`USER_INTERNAL_ADMIN_ROLE_TOKEN` нужен для операций выдачи, просмотра и отзыва admin-роли в user-service.

Явные переменные БД (рекомендуется задать в `.env`, чтобы не полагаться на fallback):

```bash
export USER_SERVICE_DB_HOST="user-service-db"
export USER_SERVICE_DB_PORT="5432"
export USER_SERVICE_DB_NAME="flexikanban_users"
export USER_SERVICE_DB_USER="postgres"
export USER_SERVICE_DB_PASSWORD="***"
export PROJECT_SERVICE_DB_HOST="project-service-db"
export PROJECT_SERVICE_DB_PORT="5432"
export PROJECT_SERVICE_DB_NAME="flexikanban_projects"
export PROJECT_SERVICE_DB_USER="postgres"
export PROJECT_SERVICE_DB_PASSWORD="***"
export NOTIFICATION_SERVICE_DB_HOST="notification-service-db"
export NOTIFICATION_SERVICE_DB_PORT="5432"
export NOTIFICATION_SERVICE_DB_NAME="flexikanban_notifications"
export NOTIFICATION_SERVICE_DB_USER="postgres"
export NOTIFICATION_SERVICE_DB_PASSWORD="***"
export MODERATION_MONGO_HOST="moderation-service-db"
export MODERATION_MONGO_PORT="27017"
export MODERATION_MONGO_DATABASE="moderation"
export MODERATION_MONGO_USER="moderation"
export MODERATION_MONGO_PASSWORD="***"
export CHAT_CASSANDRA_HOSTS="flexikanban-cassandra"
export CHAT_CASSANDRA_PORT="9042"
export CHAT_CASSANDRA_KEYSPACE="flexikanban_chat"
export CHAT_CASSANDRA_USERNAME="cassandra"
export CHAT_CASSANDRA_PASSWORD=""
export MONGO_EXPRESS_URL="/admin/db/external/mongo-express/"
export CASSANDRA_WEB_URL="/admin/db/external/cassandra-web/"
```

Дополнительно для Adminer:

```bash
export ADMINER_PUBLIC_URL="/admin/db/adminer/"
export ADMINER_CONNECTIONS_JSON='[{"name":"User Service DB","driver":"pgsql","server":"user-service-db","database":"flexikanban_users","username":"postgres","password":"secret"},{"name":"Project Service DB","driver":"pgsql","server":"project-service-db","database":"flexikanban_projects","username":"postgres","password":"secret"},{"name":"Notification Service DB","driver":"pgsql","server":"notification-service-db","database":"flexikanban_notifications","username":"postgres","password":"secret"},{"name":"Moderation Service DB (mongo-express)","driver":"external","server":"mongo-express","database":"moderation","username":"moderation","password":"","url":"/admin/db/external/mongo-express/"},{"name":"Chat Service DB (cassandra-web)","driver":"external","server":"cassandra-web","database":"flexikanban_chat","username":"cassandra","password":"","url":"/admin/db/external/cassandra-web/"}]'
```

## Запуск

| Режим | Команда | Назначение |
|---|---|---|
| Основной стек | `make up` | Поднимает backend-сервисы без админки |
| Стек + админка | `make up-admin` | Поднимает backend + `admin-panel` + `adminer` |
| Только админка | `make admin-panel-docker` | Быстрый запуск `admin-panel` и `adminer` |

Остановить:

```bash
make down
make admin-panel-down
```

## Разделы панели

Секция `API Keys` по умолчанию скрыта (`ADMIN_PANEL_SHOW_KEYS=false`).
Если нужно вернуть ее в интерфейс, установите `ADMIN_PANEL_SHOW_KEYS=true`.

### Логи сервисов
Кнопки в разделе логов показывают последние строки:

- из Loki напрямую: `user-service`, `email-service`, `email-sender`, `project-service`, `chat-service`, `notification-service`, `moderation-service`;
- из Docker (fallback): базы данных, Kafka и смежные инфраструктурные сервисы, а также fallback при недоступности Loki.
- если в Loki временно пусто, админка автоматически показывает `Docker fallback` для тех сервисов, где он доступен.
- окно выборки Loki по умолчанию: `180` минут (`LOKI_QUERY_WINDOW_MINUTES`).

- `user-service`
- `email-service`
- `email-sender`
- `project-service`
- `chat-service`
- `user-service-db`
- `project-service-db`
- `notification-service-db`
- `moderation-service-db`
- `kafka`
- `kafka-sync`
- `kafka-chat`
- `kafka-moderation`
- `moderation-service`
- `notification-service`

### Авторизация и роли
- Обычный admin-вход выполняется по `email + password` через `user-service`.
- Для owner сохранён локальный fallback: `ADMIN_PANEL_OWNER_EMAIL + ADMIN_PANEL_PASSWORD` без обязательного обращения к `user-service`.
- Дополнительно поддержан SSO-bootstrap: если первый неавторизованный запрос в админку уже пришёл с `Authorization: Bearer <access_token>` от `user-service`, панель поднимет свою server-side сессию без повторного ввода пароля.
- Access token после такого bootstrap хранится на серверной стороне по ссылке из сессии и потом переиспользуется для прямых вызовов `email-service`.
- Роль панели определяется не из JWT claims, а через `GET /api/users/profile/me` в `user-service`; `admin` разрешается только если роль есть в `profile.roles`, `owner` может дополнительно определяться по совпадению email с `ADMIN_PANEL_OWNER_EMAIL`.
- Разрешены только роли `admin`/`owner`.
- Для owner ограничение по IP access-list применяется только если `ADMIN_PANEL_ENFORCE_OWNER_IP_ALLOWLIST=true`.
- Для admin включено требование смены пароля раз в 30 дней (через `user-service`).

### Owner Access List
- В панели owner может добавлять/удалять IP для собственного доступа.
- Если список пустой, ограничение по IP временно не применяется.

### Owner: выдача роли admin
- Для owner доступен блок выдачи роли `admin` существующему пользователю по email.
- Операция использует внутренний endpoint `user-service` и требует `USER_INTERNAL_API_TOKEN`.

### Отдельная БД админки
- Данные админки вынесены в отдельную PostgreSQL БД `admin-panel-db`.
- Используется отдельная изолированная сеть `admin-panel-net`, где находятся только `admin-panel` и `admin-panel-db`.
- Хранимые сущности: owner IP allowlist, политика ротации паролей admin, запросы согласия пользователя, шаблоны маркетинговых писем, лог кампаний.
- Для маркетинговых шаблонов дополнительно сохраняется `builder_schema` (JSON-схема блоков конструктора) и сгенерированный `body_template` (HTML письма).

### Сетка уведомлений
- Раздел `Сетка уведомлений` управляет delivery-slots notification-service.
- При удалении слота пользователи автоматически переносятся на ближайший слот.
- Notification-service создаёт user notice о переносе/изменении слота.

### Доступ к данным пользователя
- Раздел `Доступ к данным пользователя` создаёт запрос согласия.
- Пользователь подтверждает доступ по ссылке `.../admin/user-access/consent/<token>`.
- До подтверждения сводка пользователя недоступна.
- После подтверждения админ видит только сводку проектов (без структуры досок/колонок/тасков).

### Маркетинговая рассылка
- В админке доступен раздел маркетинговых кампаний.
- Поддерживается:
  - визуальный конструктор письма (блоки: заголовок, текст, картинка, кнопка, разделитель, отступ, HTML-блок);
  - настройка оформления (фон письма, фон контейнера, ширина контейнера, шрифт);
  - live preview собранного письма прямо в админке;
  - сохранение шаблона с `subject_template`, сгенерированным HTML `body_template` и `builder_schema`;
  - отправка по сохранённому шаблону;
  - одноразовая отправка «из конструктора» без сохранения шаблона;
  - полностью кастомная отправка (без шаблона и без конструктора);
  - отдельная аварийная отправка `Maintenance Mail` напрямую через `email-service`, без зависимости от `notification-service`.
- Обычная маркетинговая рассылка отправляется только пользователям, подписанным на маркетинговую рассылку.
- Список подписчиков для маркетинговой рассылки и для `Maintenance Mail` берётся из `user-service` internal endpoint, если он доступен.
- Backend endpoint аварийной рассылки: `POST /admin/api/marketing/maintenance/send`.
- `Maintenance Mail` умеет отправлять письмо на ручной список адресов (строки/запятые) и подходит для тестовых сценариев или для случая, когда остальные сервисы кроме почты недоступны.
- Если включён флаг подписчиков, админка пытается добрать адреса из `user-service`; если `user-service` недоступен, но ручные адреса заданы, отправка всё равно выполняется по ручному списку с warning.
- Для прямой отправки через `email-service` админка использует SSO access token текущей admin-сессии и шлёт Bearer в `POST /api/email/priority/send`.
- `email-service` пропускает в REST только Bearer токены с `ROLE_ADMIN` или `ROLE_OWNER`; обычный пользовательский access token получит `403`.
- Если вход был выполнен без токена, нужно заново открыть админку с `Authorization: Bearer <access_token>` или войти через `user-service`.
- Для переменных шаблона доступны:
  - `{{content}}` (поле контента из формы отправки);
  - дополнительные переменные из JSON поля `Переменные` (например `{"project_name":"FlexiKanban"}` -> `{{project_name}}`).

Быстрый сценарий сборки и отправки:
1. В блоке `Конструктор шаблона` соберите письмо из блоков и проверьте `Предпросмотр`.
2. Заполните `Слаг`, `Название`, `Шаблон темы`.
3. Нажмите `Сохранить шаблон`, если шаблон нужен повторно.
4. Для одноразовой отправки включите чекбокс `Одноразово из конструктора (без сохранения шаблона)`.
5. Заполните `Контент` и (опционально) `Переменные (JSON)`.
6. Нажмите `Отправить рассылку`.

Примечание:
- Поле `Custom subject/body` используется только когда рассылка идёт без шаблона и без режима одноразовой отправки из конструктора.

### Модерация контента
- В админке есть раздел `Модерация контента` для работы со словарём moderation-service и просмотра модерируемых полей.
- Доступ к разделу требует настроенного `MODERATION_SERVICE_BASE`, admin key (`MODERATION_ADMIN_API_KEY` или `ADMIN_API_KEY`) и подписанных admin-panel заголовков через `ADMIN_PANEL_REQUEST_SIGNING_SECRET`.
- Добавление нового значения в словарь:
  1. Введите `Термин`.
  2. Выберите `Severity` (`hard` или `soft`).
  3. Нажмите `Сохранить термин`.
- Для существующего термина доступны быстрые действия:
  - `Сделать soft/hard` (переключение severity);
  - `Удалить` (по `normalized` значению).
- Для image moderation основной сценарий в админке:
  1. Прикрепите изображение в блоке `Blocked Images`.
  2. Нажмите `Сохранить изображение`.
  3. Админка отправит файл в `moderation-service`, а сервис сам посчитает и сохранит `sha256` + `dhash`.
- Ручной ввод `Manual Hash` оставлен как резервный/служебный режим, если нужно добавить конкретный `sha256:<hex>` или `dhash:<hex>` без файла.
- Таблица `Модерируемые поля` показывает последние значения из `moderation_state` и помогает проверять, что попадёт в EOD-перепроверку.
- После добавления/удаления терминов сервис показывает заметку о `EOD recheck` — ранее промодерированные поля перепроверяются по расписанию.

Admin API админки для модерации:
- `GET /admin/api/moderation/terms` — список терминов.
- `POST /admin/api/moderation/terms` — добавить/обновить термин (`{"term":"...", "severity":"hard|soft"}`).
- `DELETE /admin/api/moderation/terms/{normalized}` — удалить термин.
- `GET /admin/api/moderation/images` — список image hash.
- `POST /admin/api/moderation/images` — добавить image hash вручную (`{"hash":"..."}`) или загрузить `multipart/form-data` с полем `file`.
- `DELETE /admin/api/moderation/images/{hash}` — удалить image hash.
- `GET /admin/api/moderation/states?limit=200&only_blurred=true` — список последних moderation state.

### Grafana
- В панели есть встроенный блок Grafana (iframe) на дашборд `flexikanban-overview`.
- Дашборды создаются автоматически через provisioning (`grafana-dashboards.yml` + `grafana/dashboards/*.json`).
- По умолчанию используются URL `/grafana/d/flexikanban-overview/...` и `/grafana/explore`.
- Для сервера это работает через nginx reverse-proxy на порт `3001` (location `/grafana/`).

### Adminer
- Раздел открывается при наличии `ADMINER_CONNECTIONS_JSON`.
- Если задан `ADMINER_ACCESS_TOKEN`, сначала потребуется разблокировка токеном.
- URL берется из `ADMINER_PUBLIC_URL` (обычно `/admin/db/adminer/`).
- `Notification Service DB` подключается через тот же список `ADMINER_CONNECTIONS_JSON`.
- Для `Moderation Service DB` используется отдельный UI `mongo-express`.
- Для `Chat Service DB` используется отдельный UI `cassandra-web` (fallback — `cqlsh`).
- Все DB UI доступны только через защищённые маршруты `/admin/db/...` после логина в админку.

### Swagger UI
Встроенный просмотр спецификаций:

- `user-service`
- `email-service`
- `project-service`
- `chat-service`
- `notification-service`

Каждую спецификацию можно открыть во весь экран или в новой вкладке.

## Docs Hub и новая структура документации
Docs Hub индексирует markdown-файлы из:

- `README.md`
- `admin_panel/USER_GUIDE.md`
- `docs/**`

С учетом новой структуры проекта это включает:

- `docs/services/*` (по сервисам)
- `docs/operations/*` (операционные инструкции)
- `docs/architecture/*`
- `docs/diagrams/*`

Особенности:

- Поиск по названию и пути файла в боковой панели.
- Глобальный поиск по содержимому: `Ctrl + K`.
- Внутренние markdown-ссылки между разделами открываются в пределах Docs Hub.
- TOC (оглавление) формируется автоматически по `H1-H3`.
- Markdown-списки вида `- текст` считаются базовым поддерживаемым форматом для документации, которую читает админка.
- Для коротких перечислений в Docs Hub рекомендуется использовать именно маркер `-`, чтобы форматирование в админке оставалось предсказуемым.

## Логика папок в Docs Hub
Docs Hub строит структуру документов по правилам на backend (`admin_panel/services/docs_service.py`), а не через прямой обход браузером.

Как это работает:

- Источники сканирования фиксированы: `README.md`, `admin_panel/USER_GUIDE.md`, `docs/**`.
- В индекс попадают только реальные `.md` файлы внутри репозитория.
- Дубли по пути убираются (если файл встречается в нескольких источниках, в индекс попадет один раз).
- Для каждого файла рассчитывается `section` (используется для группировки и сортировки в списке):
  - `docs/services/<service>/**` -> `docs/services/<service>`
  - `docs/<folder>/**` -> `docs/<folder>`
  - прочие пути -> первый сегмент пути (например `admin_panel/...`).
- Список документов сортируется по `section`, затем по пути файла.
- При открытии документа путь нормализуется и проверяется на выход за пределы проекта (защита от path traversal).
- Внутренние markdown-ссылки на `.md` автоматически переписываются в переход внутри Docs Hub.
- Внешние ссылки (`http/https`) остаются внешними и не перехватываются Docs Hub.
- Простые markdown-списки `- текст` проходят через backend-конвертер без специальной обработки и должны использоваться как основной формат списков в документации.

## Архитектура фронта админки
Код дашборда вынесен из шаблона в модульную структуру:

- `admin_panel/static/js/dashboard/api/*` — запросы к backend API.
- `admin_panel/static/js/dashboard/types/*` — состояния и константы.
- `admin_panel/static/js/dashboard/view/*` — DOM-рендеринг.
- `admin_panel/static/js/dashboard/business/*` — бизнес-логика.

Другие frontend-фичи также вынесены по функциональным папкам:

- `admin_panel/static/js/docs/{types,api,view,business}/*`
- `admin_panel/static/js/swagger/{types,api,view,business}/*`
- `admin_panel/static/js/adminer/{types,api,view,business}/*`

CSS разделен на части:

- `admin_panel/static/css/base.css`
- `admin_panel/static/css/layout.css`
- `admin_panel/static/css/keys.css`
- `admin_panel/static/css/swagger.css`
- `admin_panel/static/css/responsive.css`
- `admin_panel/static/css/docs.css`

Файл `admin_panel/static/css/admin.css` теперь выступает агрегатором `@import`.

## Частые проблемы
- **Пустые логи user/email**: проверьте доступность Loki (`LOKI_BASE_URL`) и профиль `prod,monitoring` у сервисов.
- **Пустые логи остальных сервисов**: проверьте, что `admin-panel` имеет доступ к `/var/run/docker.sock`.
- **Swagger не грузится**: убедитесь, что `admin-panel` и сервисы подключены к `monitoring-net`, и используются адреса `user-service`, `email-service`, `project-service`, `chat-service`, `notification-service`.
- **Adminer не открывается**: проверьте `ADMINER_PUBLIC_URL` и reverse-proxy (nginx).
- **Grafana не открывается в панели**: проверьте location `/grafana/` в nginx и состояние контейнера `grafana`.
- **Нет документов в Docs Hub**: проверьте наличие `.md` файлов в `docs/` и права чтения.
