# Инфраструктура и окружение

Навигация
- [Общая документация](../README.md)
- [Архитектура](README.md)
- Разделы: [инфраструктура](infrastructure.md) | [потоки](flows.md)
- [Микросервисы](../services/README.md)
- [Операции](../operations/README.md)
- [Диаграммы](../diagrams/c4/flexikanban)


Kafka / Zookeeper
- В docker-compose.yml есть четыре Kafka кластера:
  - kafka + zookeeper - общий Kafka (email-service/email-sender и др.).
  - kafka-sync + zookeeper-sync - Kafka для user sync.
  - kafka-chat + zookeeper-chat - Kafka для chat-events.
  - kafka-moderation + zookeeper-moderation - Kafka для moderation pipeline.
- Schema Registry подключен к kafka.
- Во всех 4 Kafka кластерах включен надежный baseline:
  - `acks`/ISR-safe профиль, отключен unclean leader election;
  - поддержка transactional/idempotent producer сценариев;
  - ограничения retention/segment/message size вынесены в env.

Базы данных
- В `docker-compose.yml` используются отдельные хранилища на сервис:
  - PostgreSQL: `user-service-db`, `project-service-db`, `notification-service-db`
  - MongoDB (NoSQL): `moderation-service-db`
- Каждый микросервис подключается к своей БД через собственные env и может быть вынесен на отдельный DB-сервер.
- Chat Service (опционально) требует Cassandra.

Наблюдаемость
- docker-compose-monitoring.yml поднимает:
  - Prometheus
  - VictoriaMetrics
  - Loki
  - Grafana

Смотреть подробнее
- docker-compose.yml
- docker-compose-monitoring.yml
- prometheus.yml, grafana-datasources.yml, loki-config.yml
