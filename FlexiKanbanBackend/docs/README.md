# FlexiKanbanBackend - общая документация

Навигация
- [Микросервисы](services/README.md)
- [Архитектура](architecture/README.md)
- [Операции](operations/README.md)
- [CI/CD](operations/ci-cd.md)
- [Изменения 2026-02-22](operations/changes-2026-02-22.md)
- [Диаграммы](diagrams/c4/flexikanban)


Коротко о проекте
- Набор микросервисов для канбан‑системы: пользователи, проекты, чаты, почта, уведомления, модерация.
- Сервисы общаются через HTTP/gRPC и Kafka.
- Наблюдаемость встроена через Prometheus/VictoriaMetrics/Loki/Grafana.
- Для контента реализован async moderation pipeline (Kafka) + safe mode выдача в project/chat API.

Модули (кратко)
- User Service - пользователи, аутентификация, JWT, профили. Подробно: [User Service](services/user-service/README.md)
- Project Service - проекты, порядок, файлы. Подробно: [Project Service](services/project-service/README.md)
- Chat Service - чаты и сообщения. Подробно: [Chat Service](services/chat-service/README.md)
- Email Service - отправка писем (REST + gRPC). Подробно: [Email Service](services/email-service/README.md)
- Email Sender - воркер отправки писем из Kafka. Подробно: [Email Sender](services/email-sender/README.md)
- Notification Service - плановые уведомления по каналам. Подробно: [Notification Service](services/notification-service/README.md)
- Moderation Service - модерация текста и файлов (текст/изображения). Подробно: [Moderation Service](services/moderation-service/README.md)

Где подробности по микросервисам
- [docs/services/README.md](services/README.md)

Архитектура и потоки
- [docs/architecture/README.md](architecture/README.md)

Операции и запуск
- [docs/operations/README.md](operations/README.md)
- [docs/operations/ci-cd.md](operations/ci-cd.md)
- [docs/operations/monitoring.md](operations/monitoring.md)
- [docs/operations/changes-2026-02-22.md](operations/changes-2026-02-22.md)

Форматирование для Docs Hub в админке
- Для обычных перечислений используйте markdown-списки вида `- текст`.
- Такой формат стабильно отображается в Docs Hub и не требует специальных соглашений на стороне админки.

Диаграммы
- [docs/diagrams/c4/flexikanban](diagrams/c4/flexikanban)
- [docs/diagrams/ci-cd](diagrams/ci-cd) - sequence-диаграммы CI/CD по этапам

Дерево документации
```
docs/
  README.md
  architecture/
    README.md
    infrastructure.md
    flows.md
  services/
    README.md
    chat-service/
      README.md
      api.md
      config.md
      data.md
    project-service/
      README.md
      technical.md
      business.md
      api.md
      data.md
      user-sync.md
      storage.md
    user-service/
      README.md
      api.md
      config.md
      security.md
      data.md
      outbox.md
    email-service/
      README.md
      api.md
      config.md
      grpc.md
      kafka.md
    email-sender/
      README.md
      config.md
      kafka.md
      smtp.md
    notification-service/
      README.md
      config.md
      flow.md
      templates.md
    moderation-service/
      README.md
      technical.md
      business.md
      api.md
      data.md
      pipeline.md
  operations/
    README.md
    ci-cd.md
    monitoring.md
    changes-2026-02-22.md
  diagrams/
    ci-cd/
      flexikanban-cd-backend-postdeploy-sequence.puml
      flexikanban-cd-full-deploy-sequence.puml
      flexikanban-cd-gates-prepare-sequence.puml
      flexikanban-ci-baseline-sequence.puml
      flexikanban-ci-cd-sequence.puml
    c4/
      flexikanban/
```
