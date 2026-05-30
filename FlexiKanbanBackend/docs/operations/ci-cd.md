# CI/CD и безопасность GitHub Actions

## Что изменено
- Монолитный workflow разделен на два файла:
  - `.github/workflows/ci.yml` - CI baseline (проверки + условный запуск тестов по изменениям/тегу).
  - `.github/workflows/deploy.yml` - production deploy.
- В CI добавлен отдельный job `moderation-tests` для `moderation-service` с подробным отчетом по тестам:
  - общий итог (`total/pass/fail/skip/unknown`);
  - разбивка по категориям (`text moderation`, `file moderation`, `pipeline/recheck`, `other`);
  - матрица всех тестов (что тестируется и статус);
  - отдельный блок падений с деталями `input/expected/actual`.
- В CI добавлен отдельный job `user-service-tests` для `user-service` с подробным отчетом:
  - общий итог (`total/pass/fail/error/skip`);
  - разбивка по категориям (`service logic`, `controllers`, `security/jwt`, `validation`, `web/cookies`, `smoke`);
  - матрица всех тестов;
  - отдельный блок падений с деталями `input/expected/actual`.
- В CI добавлен отдельный job `notification-service-tests` для `notification-service` с подробным отчетом:
  - общий итог (`total/pass/fail/error/skip`);
  - разбивка по категориям (`config`, `templates`, `scheduler`, `models/validation`, `api`, `other`);
  - матрица всех тестов;
  - отдельный блок падений с деталями ошибок.
- В CI добавлен отдельный job `email-service-tests` для `email-service` с подробным отчетом:
  - общий итог (`total/pass/fail/error/skip`);
  - разбивка по категориям (`validation`, `controllers/rest`, `grpc`, `kafka`, `security`, `config`, `service logic`, `smoke`);
  - матрица всех тестов;
  - отдельный блок падений с деталями `input/expected/actual`.
- В CI добавлен отдельный job `email-sender-tests` для `email-sender` с подробным отчетом:
  - общий итог (`total/pass/fail/error/skip`);
  - разбивка по категориям (`service logic`, `kafka consumer`, `kafka config`, `security`, `metrics/config`, `smoke`);
  - матрица всех тестов;
  - отдельный блок падений с деталями `input/expected/actual`.
- Для CI добавлены скрипты:
  - `scripts/ci/run-moderation-tests.sh`
  - `scripts/ci/moderation_test_report.py`
  - `scripts/ci/run-user-service-tests.sh`
  - `scripts/ci/user_service_test_report.py`
  - `scripts/ci/run-notification-service-tests.sh`
  - `scripts/ci/notification_service_test_report.py`
  - `scripts/ci/run-email-service-tests.sh`
  - `scripts/ci/email_service_test_report.py`
  - `scripts/ci/run-email-sender-tests.sh`
  - `scripts/ci/email_sender_test_report.py`
- Deploy workflow разделен на отдельные jobs:
  - `security-gates`
  - `prepare-release`
  - `deploy-release`
  - `post-deploy`
- Все внешние actions закреплены по commit SHA.
- В SSH/SCP шагах включена проверка `fingerprint`.
- Ограничены права `GITHUB_TOKEN` (`contents: read`).
- `actions/checkout` выполняется с `persist-credentials: false`.
- Добавлен `concurrency` для защиты от параллельных конфликтующих запусков.
- Автодеплой запускается только после успешного `CI Baseline` (через `workflow_run`).

## Новая структура пайплайнов

## Сквозные sequence-диаграммы CI/CD
- Диаграммы разнесены по этапам, чтобы SVG-рендер PlantUML не упирался в лимит длины HTTP-запроса:
  - [обзорный путь CI/CD](../diagrams/ci-cd/flexikanban-ci-cd-sequence.puml);
  - [базовая CI-проверка](../diagrams/ci-cd/flexikanban-ci-baseline-sequence.puml);
  - [CD-гейты и подготовка релиза](../diagrams/ci-cd/flexikanban-cd-gates-prepare-sequence.puml);
  - [полный деплой в production](../diagrams/ci-cd/flexikanban-cd-full-deploy-sequence.puml);
  - [точечный деплой backend-сервисов и проверки после деплоя](../diagrams/ci-cd/flexikanban-cd-backend-postdeploy-sequence.puml).
- Обзорная схема показывает сквозной маршрут от pull request, push или ручного запуска до выбора сценария деплоя.
- Подробные схемы описывают обязательные CI-гейты, определение измененных сервисов, условные тестовые задания, агрегирующий статус CI, автоматический деплой после зеленого CI, ручной деплой, подтверждение окружения `production`, проверку секретов и SSH-отпечатка, подготовку каталога релиза, SCP, полный деплой в production, точечный деплой backend-сервисов, проверку после деплоя и ветку отката при ошибке полного деплоя.

### 1) CI Baseline (`.github/workflows/ci.yml`)
- `workflow-security`: проверяет, что все `uses:` в workflow закреплены по 40-символьному SHA.
- `shell-syntax`: проверяет синтаксис shell-скриптов (`bash -n`).
- `changes`: определяет область запуска тестов:
  - если в commit message есть `[test]`, запускаются все тестовые jobs;
  - иначе запускаются только тесты сервисов, где есть изменения по путям.
- `moderation-tests`: запускает `moderation-service` тесты и формирует отчет в логах + `GITHUB_STEP_SUMMARY`.
- `user-service-tests`: запускает `user-service` unit-heavy тесты и формирует отчет в логах + `GITHUB_STEP_SUMMARY`.
- `notification-service-tests`: запускает `notification-service` unit-heavy тесты и формирует отчет в логах + `GITHUB_STEP_SUMMARY`.
- `email-service-tests`: запускает `email-service` unit-heavy тесты и формирует отчет в логах + `GITHUB_STEP_SUMMARY`.
- `email-sender-tests`: запускает `email-sender` unit-heavy тесты и формирует отчет в логах + `GITHUB_STEP_SUMMARY`.
- `ci-status`: агрегирующий статус для branch protection.

### 2) Deploy Production (`.github/workflows/deploy.yml`)
- `security-gates`: валидация контекста запуска и обязательных секретов.
- `prepare-release`: checkout нужного ref, вычисление `REBUILD_DB`, подготовка и копирование релиза на сервер.
- `deploy-release`: основной деплой и перезапуск стека.
- `deploy-backend-service`: точечный деплой одного backend-сервиса без поднятия зависимостей, вручную или по deploy-тегу в commit message.
- `post-deploy`: быстрая проверка контейнеров после релиза.

## Что нужно сделать в GitHub (пошагово)

### Шаг 1. Добавить secret `SERVER_FINGERPRINT`
1. На сервере получи fingerprint SSH host key:
   - `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub -E sha256`
2. Скопируй значение вида `SHA256:...`.
3. В GitHub:
   - `Repository -> Settings -> Secrets and variables -> Actions -> New repository secret`
   - Name: `SERVER_FINGERPRINT`
   - Value: `SHA256:...`

Альтернатива (если нет root на сервере):
`ssh-keyscan -t ed25519 YOUR_HOST 2>/dev/null | ssh-keygen -lf - -E sha256`
Используй только если канал получения ключа доверенный.

### Шаг 2. Проверить обязательные secrets деплоя
В `Repository secrets` должны быть:
- `SERVER_HOST`
- `SERVER_USER`
- `SSH_KEY`
- `SERVER_FINGERPRINT`

### Шаг 3. Настроить environment `production`
1. `Repository -> Settings -> Environments -> New environment`
2. Имя: `production`
3. Включить `Required reviewers` (минимум 1-2 человека).
4. При необходимости включить `Wait timer`.

`security-gates` использует этот environment и будет ждать approval перед деплоем.

### Шаг 4. Настроить Branch protection для `main`
1. `Repository -> Settings -> Branches -> Add rule` (или Ruleset).
2. Для `main` включить минимум:
   - Require a pull request before merging.
   - Require status checks to pass before merging.
   - В required checks добавить `CI Status`.
   - Restrict who can push to matching branches (рекомендуется).
   - Require linear history / signed commits (по вашей политике).

### Шаг 5. Ограничить возможность изменения workflow-файлов
Рекомендуется добавить `CODEOWNERS` на `.github/workflows/*`, чтобы изменение CI/CD шло через отдельное review ответственных.

## Как теперь деплоить

### Вариант A. Обычный поток (рекомендуется)
1. Открываешь PR в `main`.
2. Дожидаешься зеленого `CI Baseline` (ключевой чек: `CI Status`).
3. Мержишь PR.
4. После merge в `main` запускается `Deploy Production` автоматически. Если в merge/squash commit message есть deploy-тег, workflow выберет режим по нему.
5. Approver подтверждает deployment в environment `production`.
6. Смотришь jobs `deploy-release` и `post-deploy`.

### Вариант B. Ручной деплой
1. `GitHub -> Actions -> Deploy Production -> Run workflow`.
2. Параметры:
   - `ref`: оставить `main`.
   - `deploy_mode`: `auto`, если надо читать deploy-тег из последнего commit message, или `full` для явного полного деплоя.
   - `backup_db`: `true` почти всегда.
   - `rebuild_db`: `true` только для осознанного сброса DB volumes.
3. Запустить workflow.
4. Подтвердить deployment в `production` (если включены reviewers).

### Deploy-теги в commit message
GitHub Actions UI не умеет динамически автозаполнять поля по выбранному коммиту, поэтому автозаполнение реализовано внутри workflow через `deploy_mode=auto`.

Поддерживаемые теги:
- `[deploy:full]` - полный production-деплой.
- `[deploy:admin-panel]` - пересобрать и перезапустить только `admin-panel`.
- `[deploy:notification-service]` - пересобрать и перезапустить только `notification-service`.
- `[deploy:user-service]`, `[deploy:project-service]`, `[deploy:chat-service]`, `[deploy:email-service]`, `[deploy:email-sender]`, `[deploy:moderation-service]` - аналогично для остальных backend-сервисов.
- `[deploy:all-backend]` - пересобрать и перезапустить все backend-сервисы из allowlist без DB.

Теги можно писать в squash/merge commit message перед merge в `main`. После зеленого `CI Baseline` deploy сам выберет `deploy_mode=backend-service` и нужный список `backend_services`. Если service-тегов несколько, workflow пересобирает и запускает их одним backend-only job:

```text
[feat] notification + admin [deploy:admin-panel] [deploy:notification-service]
```

Если deploy-тега нет, `auto` работает как обычный полный деплой.

### Вариант C. Точечный backend-деплой без DB
Используется, когда надо без SSH/консоли пересобрать и перезапустить один backend-сервис, не трогая базы и остальной стек.

Автоматический запуск через commit message:
1. Добавить в merge/squash commit message тег выбранного сервиса, например `[deploy:admin-panel]`, или несколько тегов: `[deploy:admin-panel] [deploy:notification-service]`.
2. Смёржить в `main` после зеленого CI.
3. Подтвердить deployment в `production`.

Ручной запуск:
1. `GitHub -> Actions -> Deploy Production -> Run workflow`.
2. Параметры:
   - `ref`: оставить `main`.
   - `deploy_mode`: `backend-service`.
   - `backend_service`: выбрать сервис из списка для одного сервиса.
   - `backend_services`: заполнить через пробел или запятую для нескольких сервисов, например `admin-panel notification-service`. Если поле заполнено, оно используется вместо `backend_service`.
   - `backup_db`: можно оставить любым, в этом режиме workflow принудительно отключает DB backup.
   - `rebuild_db`: можно оставить `false`, в этом режиме workflow принудительно запрещает rebuild DB.
3. Запустить workflow.
4. Подтвердить deployment в `production`.

Что делает workflow:
- копирует текущий `main` в новый release-каталог;
- пересобирает только выбранные сервисы;
- удаляет только старые контейнеры с label `com.docker.compose.service=<service>` для выбранных сервисов;
- запускает выбранные сервисы одним вызовом `docker compose up -d --no-deps --no-build --force-recreate <services>`;
- проверяет `healthy`, если у сервиса есть healthcheck, иначе проверяет состояние `running`.

Что workflow не делает:
- не запускает `docker compose down`;
- не удаляет и не пересоздает DB volumes;
- не перезапускает `*-db` сервисы;
- не поднимает зависимости выбранного сервиса из-за `--no-deps`.

Для проблемы вида `NameResolutionError` из `admin-panel` к `notification-service` сначала выбирай `backend_service=admin-panel`, потому что DNS выполняется внутри контейнера админки. Если сам `notification-service` не стартует или падает healthcheck, выбирай `backend_service=notification-service`.

## Как использовать флаг `rebuild-db`
- Автоматически: добавь `rebuild-db` в commit message (или имя ветки) перед merge в `main`.
- Ручной запуск: выставь `rebuild_db=true` при `Run workflow`.

Использовать только когда точно нужен пересозданный DB volume.

## Как теперь работают тесты moderation-service в CI

1. Job `moderation-tests` запускает:
   - `go test ./... -json -count=1` внутри `moderation-service`;
   - затем `scripts/ci/moderation_test_report.py` для агрегации отчета.
2. В отчете всегда есть:
   - `Overall` (сколько прошло/упало всего);
   - `Category Totals` (сколько прошло/упало по типам модерации);
   - `Test Matrix` (таблица: тест, что тестирует, категория, статус);
   - `Failed Tests` (детали ошибки с входом/ожиданием/фактом).
3. Если любой тест упал, job завершится с ошибкой и:
   - в GitHub log появятся `::error` annotations;
   - в summary будет блок с проваленными тестами.
4. Job запускается только если:
   - в коммитах есть `[test]`; или
   - изменены файлы в `moderation-service/`.

## Как добавлять новые тесты, чтобы отчет был полезным

1. Пиши тесты table-driven с `t.Run(...)` для под-кейсов.
2. В `t.Fatalf(...)` всегда указывай:
   - `input=...`
   - `expected...=...`
   - `actual...=...`
3. Для автокатегоризации используй в имени теста ключевые слова:
   - текст: `TextModeration`, `ModerateText`, `Term`;
   - файлы/изображения: `FileModeration`, `Image`, `DHash`;
   - pipeline/EOD: `Pipeline`, `EOD`, `Recheck`.
4. После добавления тестов проверь локально:
   - `cd moderation-service && go test ./...`

## Как теперь работают тесты user-service в CI

1. Job `user-service-tests`:
   - поднимает зависимости для сборки (`openjdk-21-jdk`, `protobuf-compiler`, `protobuf-compiler-grpc-java-plugin`);
   - запускает `./mvnw test -DskipITs -DtrimStackTrace=false`;
   - агрегирует отчёт через `scripts/ci/user_service_test_report.py`.
2. В отчете есть:
   - `Overall` (сколько всего прошло/упало/ошибок/skip);
   - `Category Totals` по зонам (`service`, `controller`, `security`, `validation`, `web`, `smoke`);
   - `Test Matrix` (полная таблица тест-кейсов);
   - `Failed Tests` с диагностикой (`input/expected/actual`).
3. При падении:
   - job помечается failed;
   - в логах выводятся `::error` annotations;
   - `ci-status` блокирует merge в `main`.
4. Job запускается только если:
   - в коммитах есть `[test]`; или
   - изменены файлы в `user-service/`.

## Как теперь работают тесты notification-service в CI

1. Job `notification-service-tests`:
   - поднимает Python runtime и минимальные зависимости для тестов (`pydantic`, `jinja2`);
   - запускает `python3 -m unittest discover -s tests -p 'test_*.py' -v` внутри `notification-service`;
   - агрегирует отчёт через `scripts/ci/notification_service_test_report.py`.
2. В отчете есть:
   - `Overall` (сколько всего прошло/упало/ошибок/skip);
   - `Category Totals` по зонам (`config`, `templates`, `scheduler`, `models/validation`, `api`, `other`);
   - `Test Matrix` (полная таблица тест-кейсов);
   - `Failed Tests` с деталями ошибки.
3. При падении:
   - job помечается failed;
   - в логах выводятся `::error` annotations;
   - `ci-status` блокирует merge в `main`.
4. Job запускается только если:
   - в коммитах есть `[test]`; или
   - изменены файлы в `notification-service/`.

## Как теперь работают тесты email-service в CI

1. Job `email-service-tests`:
   - поднимает `openjdk-21-jdk`;
   - запускает `bash ./mvnw test -DskipITs -DtrimStackTrace=false`;
   - агрегирует отчёт через `scripts/ci/email_service_test_report.py`.
2. В отчете есть:
   - `Overall` (сколько всего прошло/упало/ошибок/skip);
   - `Category Totals` по зонам (`validation`, `controllers/rest`, `grpc`, `kafka`, `security`, `config`, `service logic`, `smoke`);
   - `Test Matrix` (полная таблица тест-кейсов);
   - `Failed Tests` с диагностикой (`input/expected/actual`).
3. При падении:
   - job помечается failed;
   - в логах выводятся `::error` annotations;
   - `ci-status` блокирует merge в `main`.
4. Job запускается только если:
   - в коммитах есть `[test]`; или
   - изменены файлы в `email-service/`.

## Как теперь работают тесты email-sender в CI

1. Job `email-sender-tests`:
   - поднимает `openjdk-21-jdk`;
   - запускает `bash ./mvnw test -DskipITs -DtrimStackTrace=false`;
   - агрегирует отчёт через `scripts/ci/email_sender_test_report.py`.
2. В отчете есть:
   - `Overall` (сколько всего прошло/упало/ошибок/skip);
   - `Category Totals` по зонам (`service logic`, `kafka consumer`, `kafka config`, `security`, `metrics/config`, `smoke`);
   - `Test Matrix` (полная таблица тест-кейсов);
   - `Failed Tests` с диагностикой (`input/expected/actual`).
3. При падении:
   - job помечается failed;
   - в логах выводятся `::error` annotations;
   - `ci-status` блокирует merge в `main`.
4. Job запускается только если:
   - в коммитах есть `[test]`; или
   - изменены файлы в `email-sender/`.

## Условный запуск тестов: `[test]` или только измененные сервисы

1. Без тега `[test]`:
   - CI анализирует diff текущего запуска;
   - `moderation-tests`, `user-service-tests`, `notification-service-tests`, `email-service-tests`, `email-sender-tests` запускаются только для реально измененных сервисов.
2. С тегом `[test]` в commit message:
   - принудительно запускаются все пять тестовых job, даже если сервисные папки не менялись.
3. Если изменения не затронули `moderation-service/`, `user-service/`, `notification-service/`, `email-service/`, `email-sender/`:
   - все пять тестовых job будут `skipped`;
   - `ci-status` останется зеленым (при условии успеха остальных gates).
4. Для `workflow_dispatch`:
   - тестовые jobs запускаются полностью.
5. Пример commit message для форс-запуска:
   - `ci: full verification [test]`

## Локальный запуск user-service тестов

1. Полный прогон:
   - `cd user-service && ./mvnw test -DskipITs`
2. Отдельный класс:
   - `cd user-service && ./mvnw -Dtest=UserServiceTest test`

## Локальный запуск notification-service тестов

1. Полный прогон:
   - `cd notification-service && python3 -m unittest discover -s tests -p 'test_*.py' -v`
2. Через CI-обертку с отчетом:
   - `bash scripts/ci/run-notification-service-tests.sh`

## Локальный запуск email-service тестов

1. Полный прогон:
   - `cd email-service && ./mvnw test -DskipITs`
2. Через CI-обертку с отчетом:
   - `bash scripts/ci/run-email-service-tests.sh`

## Локальный запуск email-sender тестов

1. Полный прогон:
   - `cd email-sender && ./mvnw test -DskipITs`
2. Через CI-обертку с отчетом:
   - `bash scripts/ci/run-email-sender-tests.sh`


## Как теперь работают тесты chat-service в CI

1. Workflow `.github/workflows/chat-service-tests.yml` запускается на `push/pull_request` при изменениях в `chat-service/**` и CI-скриптах чата.
2. Job `chat-service-tests` выполняет `bash scripts/ci/run-chat-service-tests.sh`.
3. Скрипт прогоняет `go test ./... -json -count=1` в `chat-service` и агрегирует summary через `scripts/ci/chat_service_test_report.py`.
4. При падении любого теста job завершается `failed` и workflow блокирует merge по стандартным правилам branch protection.

## Локальный запуск chat-service тестов

1. Полный прогон:
   - `cd chat-service && go test ./...`
2. Через CI-обёртку с отчётом:
   - `bash scripts/ci/run-chat-service-tests.sh`
