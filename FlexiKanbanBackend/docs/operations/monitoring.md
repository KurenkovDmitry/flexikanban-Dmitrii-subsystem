# Мониторинг

Навигация
- [Общая документация](../README.md)
- [Операции](README.md)
- [Архитектура](../architecture/README.md)
- [Микросервисы](../services/README.md)


Состав
- Prometheus (9090) - сбор метрик.
- VictoriaMetrics (8428) - долговременное хранение метрик.
- Loki (3100) - сбор логов.
- Grafana (3001 -> 3000) - визуализация.

Файлы конфигурации
- prometheus.yml - таргеты и правила скрейпа.
- grafana-datasources.yml - источники данных.
- grafana-dashboards.yml - провайдер авто-дашбордов.
- grafana/dashboards/*.json - дашборды Grafana (автозагрузка при старте).
- loki-config.yml - конфигурация Loki.

Запуск
- make monitoring-up
- (альтернатива) make ensure-network && docker compose -f docker-compose-monitoring.yml up -d

Логи сервисов в Loki
- По умолчанию контейнеры пишут логи через стандартный docker logging driver (`json-file`).
- Логи сервисов (включая `user-service`, `email-service`, `email-sender`, `project-service`, `chat-service`, `notification-service`, `moderation-service`, `admin-panel`, а также `kafka*`, `zookeeper`, базы данных, redis и прочие смежные сервисы) попадают в Loki через цепочку `Docker -> Promtail -> Loki`.
- Для профиля `prod,monitoring` root log level выставлен в `INFO` (можно переопределить через `MONITORING_ROOT_LOG_LEVEL`).
- Админка читает их через Loki API (`LOKI_BASE_URL`, по умолчанию `http://loki:3100`).

Grafana
- В monitoring-compose включены `GF_SECURITY_ALLOW_EMBEDDING=true` и анонимный `Viewer`.
- Так как Grafana публикуется через sub-path `/grafana/`, Prometheus скрейпит её метрики по `/grafana/metrics`, а не по дефолтному `/metrics`.
- Для доступа через домен используется nginx location `/grafana/`.
- Дашборды `FlexiKanban Overview`, `FlexiKanban Business Metrics` и `FlexiKanban Logs` провижинятся автоматически.
- Для `FlexiKanban Business Metrics` backend-экспортеры предсоздают пустые label-series для ключевых websocket/safe-mode/token метрик, чтобы панели показывали `0`, а не `No data` на тихом стенде.

Где смотреть
- docker-compose-monitoring.yml
- prometheus.yml
- grafana-datasources.yml
- loki-config.yml
