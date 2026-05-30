# Операции и запуск

Навигация
- [Общая документация](../README.md)
- [Микросервисы](../services/README.md)
- [Архитектура](../architecture/README.md)
- Разделы: [обзор](README.md) | [CI/CD](ci-cd.md) | [мониторинг](monitoring.md) | [изменения 2026-02-22](changes-2026-02-22.md)

## Базовый запуск
- Основной production-стек: `make up`
- Production-стек + админка (`admin-panel`, `adminer`): `make up-admin`
- Остановка основного стека: `make down`
- Полная остановка (включая profile `admin`): `make down-all`

## Срез сервисов (текущий)
- Работа с пользователем: `user-service`
- Отправка email-уведомлений: `email-service`, `email-sender`
- Основной блок и чаты: `project-service`, `chat-service`
- Модерация контента: `moderation-service`
- Инфраструктура: `user-service-db`, `project-service-db`, `notification-service-db`, `moderation-service-db`, `zookeeper`, `kafka`, `kafka-sync`, `kafka-chat`, `kafka-moderation`, `schema-registry`, `cassandra`
- Типы БД: `user/project/notification` — PostgreSQL, `moderation-service-db` — MongoDB.
- Админка: `admin-panel`, `adminer` (profile `admin`)

`notification-service` и `moderation-service` входят в текущий production-срез.

## Nginx
- Production-конфиг: `deploy/nginx/flexikanban.conf`
- Рекомендуемая схема: все сервисы публикуются только на `127.0.0.1`, внешний доступ идет через nginx.

## CI/CD (GitHub Actions)
- Workflows:
  - `.github/workflows/ci.yml` - проверки и каркас тестов.
  - `.github/workflows/deploy.yml` - production deploy.
- Деплой запускается автоматически после успешного `CI Baseline` (push в `main`) или вручную через `workflow_dispatch`.
- `deploy_mode=auto` читает deploy-теги из commit message: `[deploy:full]` для полного деплоя, `[deploy:<service>]` для точечного backend-деплоя, несколько service-тегов для нескольких сервисов или `[deploy:all-backend]` для всех backend-сервисов.
- Поддерживается флаг `rebuild-db` в commit message/branch name, а также ручной input `rebuild_db`.
- DB backup контролируется input `backup_db` (по умолчанию `true`).
- Для точечного backend-деплоя без ручной консоли есть ручной режим `deploy_mode=backend-service`.
  Он пересобирает и пересоздает только выбранные сервисы из allowlist (`admin-panel`, `user-service`, `project-service`, `chat-service`, `email-service`, `email-sender`, `notification-service`, `moderation-service`) через `--no-deps`; DB containers и DB volumes не перезапускаются.
- Детальная пошаговая инструкция: [docs/operations/ci-cd.md](ci-cd.md).
- Sequence-диаграммы CI/CD по этапам: [docs/diagrams/ci-cd](../diagrams/ci-cd). Обзорная схема: [flexikanban-ci-cd-sequence.puml](../diagrams/ci-cd/flexikanban-ci-cd-sequence.puml).
- `moderation-service` масштабируется параметром `MODERATION_SERVICE_REPLICAS` (по умолчанию 3).
- При масштабировании `moderation-service` порт `8087` не публикуется на хост, сервис доступен внутри docker-сети по имени `moderation-service:8087`.

## Подготовка сервера до первого деплоя
- Скрипт: `scripts/server-prep.sh`
- Что делает:
  - устанавливает Docker Engine + Docker Compose plugin;
  - устанавливает и настраивает nginx;
  - создает папки `releases`, `shared`, `shared/db_backups`;
  - создает (или принимает через `--env-file`) `shared/.env`;
  - создает docker network `monitoring-net`;
  - применяет nginx-конфиг для текущего API-гейтвея.
- Пример:
  - `scripts/server-prep.sh --host deploy@YOUR_SERVER --domain api.example.com`
  - с готовым env: `scripts/server-prep.sh --host deploy@YOUR_SERVER --domain api.example.com --env-file .env`
  - с офлайн-образами Kafka/ZooKeeper:
    `scripts/server-prep.sh --host deploy@YOUR_SERVER --kafka-tar ./kafka_3.7.tar --zookeeper-tar ./zookeeper_3.9.tar`

## Мониторинг
- Старт: `make monitoring-up`
- Стоп: `docker compose -f docker-compose-monitoring.yml down`
- Логи `user-service`/`email-service`/`email-sender` отправляются в Loki по умолчанию (`SPRING_PROFILES_ACTIVE=prod,monitoring` в compose).
- В админке (`admin-panel`) дополнительно доступны логи `project-service`, `chat-service`, `moderation-service` через Loki API.
- Grafana доступна через nginx по `/grafana/` и встроена в админ-панель.
- Дашборды Grafana создаются автоматически через provisioning (`grafana-dashboards.yml`, `grafana/dashboards/*.json`).

## Где смотреть
- `docker-compose.yml`
- `.github/workflows/ci.yml`
- `.github/workflows/deploy.yml`
- `docs/operations/ci-cd.md`
- `deploy/nginx/flexikanban.conf`
- `Makefile`
