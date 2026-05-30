# Project Service - файловое хранилище

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [user-sync](user-sync.md) | [storage](storage.md)


Как устроено
- Хранение локальное, путь задаётся FILES_PATH.
- Файлы пишутся в структуру: {FILES_PATH}/{projectID}/files/{fileID}.gz
- На запись используется gzip, на чтение - распаковка "на лету".
- Файлы досок сохраняются аналогично, с использованием boardID в качестве корня.
- Аватар проекта хранится как файл в том же каталоге проекта и отдаётся по /projects/{id}/avatar.

Ограничения
- Максимальный размер: 20 MiB (MaxFileSizeBytes).
- Поддерживаемые форматы: jpg/jpeg/png/heic/heif/pdf/svg/zip.

Безопасность путей
- Относительные пути проверяются, чтобы избежать traversal (.., абсолютные пути).

Где смотреть
- Реализация хранилища: ../../../project-service-main/internal/adapters/storage/local.go
- Валидация файлов: ../../../project-service-main/internal/app/file_validation.go
