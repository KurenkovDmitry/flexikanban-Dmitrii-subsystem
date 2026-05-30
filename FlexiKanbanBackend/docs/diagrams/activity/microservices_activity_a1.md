# Диаграммы деятельности микросервисов для листа A1

Основа: требования 5.1/5.2/5.5, IDEF0 `idef0_done.svg`, документация сервисов и код backend. Схемы вынесены в отдельные PUML-файлы, чтобы их можно было разместить на одном листе A1 сеткой 2 x 3 и при этом сохранить читаемость.

## Файлы

1. `user_service_activity.puml` - регистрация, подтверждение email, вход, refresh, выход, профиль, сессии, восстановление доступа и outbox user-sync.
2. `project_service_activity.puml` - проекты, доски, колонки, задачи, файлы, приглашения, модерация и кандидаты уведомлений.
3. `moderation_service_activity.puml` - проверка текста, изображений, управление правилами, `moderation_state`, EOD recheck.
4. `notification_service_activity.puml` - настройки уведомлений, user notices, плановое сканирование, gRPC candidates, публикация `email-proto`.
5. `email_subsystem_activity.puml` - `email-service`, `email-sender`, `email-priority`, `email-proto`, резервный SMTP и ручное подтверждение сообщений.
6. `admin_panel_activity.puml` - SSO/owner-вход, пользователи и права, модерация, уведомления, почта, мониторинг, документация и БД.

`microservices_activity_a1.puml` и `microservices_activity_separate.puml` оставлены как индексные листы набора.

## Компоновка На A1

Рекомендуемая сетка:

Верхний ряд:
1. `user_service_activity.puml`
2. `project_service_activity.puml`
3. `moderation_service_activity.puml`

Нижний ряд:
4. `notification_service_activity.puml`
5. `email_subsystem_activity.puml`
6. `admin_panel_activity.puml`

Смежный `chat-service` не вынесен отдельной схемой: для этой части проекта он показан как источник пользовательского контента и связок чатов в `project-service` и `moderation-service`.

## Исправление User-Service Сценария

В новой схеме письмо появляется только в конкретных ветках:

- регистрация: письмо подтверждения email и переход по `/api/users/confirm?token=...`;
- восстановление доступа: `/api/users/forgot-password`, генерация временного пароля и письмо восстановления, если email найден;
- вход: техническое письмо о входе только если такая настройка включена.

Для `forgot-password` отдельно показано, что сервис всегда возвращает `200 OK`, чтобы не раскрывать существование аккаунта.

## Проверочные Источники

- `docs/services/user-service/api.md`
- `docs/services/user-service/outbox.md`
- `docs/services/project-service/api.md`
- `docs/services/project-service/user-sync.md`
- `docs/services/moderation-service/api.md`
- `docs/services/moderation-service/pipeline.md`
- `docs/services/notification-service/flow.md`
- `docs/services/email-service/api.md`
- `docs/services/email-service/grpc.md`
- `docs/services/email-sender/kafka.md`

## Рендеринг

```bash
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/user_service_activity.puml
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/project_service_activity.puml
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/moderation_service_activity.puml
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/notification_service_activity.puml
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/email_subsystem_activity.puml
plantuml -tsvg FlexiKanbanBackend/docs/diagrams/activity/admin_panel_activity.puml
```
