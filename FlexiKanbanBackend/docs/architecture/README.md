# Архитектура (в целом)

Навигация
- [Общая документация](../README.md)
- [Микросервисы](../services/README.md)
- [Операции](../operations/README.md)
- Разделы: [обзор](README.md) | [инфраструктура](infrastructure.md) | [потоки](flows.md) | [диаграммы](../diagrams/c4/flexikanban)


Коротко
- Проект построен как набор микросервисов (Go, Java, Python).
- Коммуникации: HTTP/REST, gRPC и Kafka.
- Наблюдаемость: Prometheus + VictoriaMetrics + Loki + Grafana.

Основные компоненты
- User Service - пользователи и аутентификация (PostgreSQL, Kafka outbox).
- Project Service - проекты и файлы (PostgreSQL, опционально Kafka user sync).
- Chat Service - чаты и сообщения (Cassandra, Kafka events).
- Email Service - отправка писем (SMTP, gRPC, Kafka).
- Email Sender - воркер, отправляет письма из Kafka.
- Notification Service - плановые уведомления (gRPC, шаблоны).
- Moderation Service - модерация текста и файлов (MongoDB).

Смотреть подробнее
- [Инфраструктура и окружение](infrastructure.md)
- [Потоки данных](flows.md)
- [Диаграммы C4](../diagrams/c4/flexikanban)
