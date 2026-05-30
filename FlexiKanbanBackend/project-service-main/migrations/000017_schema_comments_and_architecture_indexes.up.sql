CREATE INDEX IF NOT EXISTS architecture_entry_source_lookup_idx
ON architecture_entry (source_id, layer_id, created_at DESC);

CREATE INDEX IF NOT EXISTS architecture_entry_layer_created_idx
ON architecture_entry (layer_id, created_at DESC);

COMMENT ON TABLE "project" IS 'Проекты пользователя и их общие настройки.';
COMMENT ON COLUMN "project"."id" IS 'Первичный ключ проекта.';
COMMENT ON COLUMN "project"."user_id" IS 'ID владельца проекта.';
COMMENT ON COLUMN "project"."title" IS 'Отображаемое название проекта.';
COMMENT ON COLUMN "project"."comment" IS 'Описание или заметка о проекте.';
COMMENT ON COLUMN "project"."is_deleted" IS 'Флаг мягкого удаления проекта.';
COMMENT ON COLUMN "project"."board_style" IS 'JSON с визуальными настройками проекта и досок.';
COMMENT ON COLUMN "project"."visible_for_roles" IS 'Список ролей, которым разрешено видеть проект.';
COMMENT ON COLUMN "project"."task_reminder_frequency" IS 'Частота автоматических напоминаний по задачам проекта.';
COMMENT ON COLUMN "project"."task_reminder_next_send" IS 'Ближайшее время отправки напоминания по проекту.';
COMMENT ON COLUMN "project"."is_favorite" IS 'Флаг, что проект отмечен пользователем как избранный.';
COMMENT ON COLUMN "project"."avatar_path" IS 'Путь к аватару проекта в файловом хранилище.';
COMMENT ON COLUMN "project"."avatar_file_type" IS 'MIME-тип файла аватара проекта.';
COMMENT ON COLUMN "project"."title_moderated" IS 'Промодерированная версия названия проекта.';
COMMENT ON COLUMN "project"."comment_moderated" IS 'Промодерированная версия описания проекта.';
COMMENT ON COLUMN "project"."title_moderated_at" IS 'Время последней модерации названия проекта.';
COMMENT ON COLUMN "project"."comment_moderated_at" IS 'Время последней модерации описания проекта.';
COMMENT ON COLUMN "project"."created_at" IS 'Время создания проекта.';
COMMENT ON COLUMN "project"."updated_at" IS 'Время последнего обновления проекта.';

COMMENT ON TABLE "project_status" IS 'Жизненный цикл и служебный статус проекта в JSON виде.';
COMMENT ON COLUMN "project_status"."id" IS 'ID проекта, для которого хранится статус.';
COMMENT ON COLUMN "project_status"."status" IS 'JSON со статусом проекта: активен, закрыт, архивирован, health и другие флаги.';

COMMENT ON TABLE "project_position" IS 'Пользовательский порядок проектов в списке.';
COMMENT ON COLUMN "project_position"."id" IS 'ID проекта.';
COMMENT ON COLUMN "project_position"."position" IS 'JSON с позицией проекта в пользовательских представлениях.';

COMMENT ON TABLE "project_template" IS 'Пользовательские шаблоны проектов.';
COMMENT ON COLUMN "project_template"."id" IS 'Первичный ключ шаблона проекта.';
COMMENT ON COLUMN "project_template"."author_id" IS 'ID пользователя, создавшего шаблон проекта.';
COMMENT ON COLUMN "project_template"."name" IS 'Название шаблона проекта.';
COMMENT ON COLUMN "project_template"."who_can_use" IS 'Список пользователей, которым разрешено использовать шаблон.';
COMMENT ON COLUMN "project_template"."description" IS 'Краткое описание сценария шаблона.';
COMMENT ON COLUMN "project_template"."comment" IS 'Дополнительный комментарий к шаблону проекта.';
COMMENT ON COLUMN "project_template"."structure" IS 'JSON со структурой проекта и архитектурными сигналами для рекомендаций.';
COMMENT ON COLUMN "project_template"."status" IS 'JSON со статусом проекта, который должен применяться из шаблона.';

COMMENT ON TABLE "project_file" IS 'Метаданные файлов, прикрепленных к проекту.';
COMMENT ON COLUMN "project_file"."id" IS 'Первичный ключ файла проекта.';
COMMENT ON COLUMN "project_file"."project_id" IS 'ID проекта, к которому относится файл.';
COMMENT ON COLUMN "project_file"."file_url" IS 'Путь или URL файла в файловом хранилище.';
COMMENT ON COLUMN "project_file"."file_type" IS 'MIME-тип файла проекта.';
COMMENT ON COLUMN "project_file"."uploaded_at" IS 'Время загрузки файла проекта.';

COMMENT ON TABLE "project_user_hidden" IS 'Связь скрытых для пользователя проектов без отзыва общих прав доступа.';
COMMENT ON COLUMN "project_user_hidden"."project_id" IS 'ID проекта, скрытого пользователем.';
COMMENT ON COLUMN "project_user_hidden"."user_id" IS 'ID пользователя, скрывшего проект.';
COMMENT ON COLUMN "project_user_hidden"."hidden_at" IS 'Время, когда проект был скрыт у пользователя.';

COMMENT ON TABLE "kanban" IS 'Доски проекта.';
COMMENT ON COLUMN "kanban"."id" IS 'Первичный ключ доски.';
COMMENT ON COLUMN "kanban"."project_id" IS 'ID проекта, которому принадлежит доска.';
COMMENT ON COLUMN "kanban"."user_id" IS 'ID пользователя, создавшего доску.';
COMMENT ON COLUMN "kanban"."template_id" IS 'ID шаблона доски, использованного при создании.';
COMMENT ON COLUMN "kanban"."title" IS 'Название доски.';
COMMENT ON COLUMN "kanban"."comment" IS 'Описание или заметка о доске.';
COMMENT ON COLUMN "kanban"."is_deleted" IS 'Флаг мягкого удаления доски.';
COMMENT ON COLUMN "kanban"."status" IS 'JSON со статусом и режимом доски.';
COMMENT ON COLUMN "kanban"."parent_id" IS 'ID родительской доски для вложенных или дочерних досок.';
COMMENT ON COLUMN "kanban"."board_style" IS 'JSON с общими визуальными настройками доски.';
COMMENT ON COLUMN "kanban"."personal_style" IS 'JSON с персональными настройками отображения доски.';
COMMENT ON COLUMN "kanban"."title_moderated" IS 'Промодерированная версия названия доски.';
COMMENT ON COLUMN "kanban"."comment_moderated" IS 'Промодерированная версия описания доски.';
COMMENT ON COLUMN "kanban"."title_moderated_at" IS 'Время последней модерации названия доски.';
COMMENT ON COLUMN "kanban"."comment_moderated_at" IS 'Время последней модерации описания доски.';

COMMENT ON TABLE "kanban_template" IS 'Переиспользуемые шаблоны досок.';
COMMENT ON COLUMN "kanban_template"."id" IS 'Первичный ключ шаблона доски.';
COMMENT ON COLUMN "kanban_template"."author_id" IS 'ID автора шаблона доски.';
COMMENT ON COLUMN "kanban_template"."name" IS 'Название шаблона доски.';
COMMENT ON COLUMN "kanban_template"."who_can_use" IS 'Список пользователей, которым доступен шаблон доски.';
COMMENT ON COLUMN "kanban_template"."description" IS 'Описание шаблона доски.';
COMMENT ON COLUMN "kanban_template"."comment" IS 'Дополнительный комментарий к шаблону доски.';
COMMENT ON COLUMN "kanban_template"."structure" IS 'JSON со структурой доски, колонок и базовых настроек.';
COMMENT ON COLUMN "kanban_template"."status" IS 'JSON со статусом доски по умолчанию.';

COMMENT ON TABLE "kanban_file" IS 'Метаданные файлов, прикрепленных к доске.';
COMMENT ON COLUMN "kanban_file"."id" IS 'Первичный ключ файла доски.';
COMMENT ON COLUMN "kanban_file"."kanban_id" IS 'ID доски, к которой относится файл.';
COMMENT ON COLUMN "kanban_file"."file_url" IS 'Путь или URL файла доски в хранилище.';
COMMENT ON COLUMN "kanban_file"."file_type" IS 'MIME-тип файла доски.';
COMMENT ON COLUMN "kanban_file"."uploaded_at" IS 'Время загрузки файла доски.';

COMMENT ON TABLE "columns" IS 'Колонки внутри досок.';
COMMENT ON COLUMN "columns"."id" IS 'Первичный ключ колонки.';
COMMENT ON COLUMN "columns"."kanban_id" IS 'ID доски, которой принадлежит колонка.';
COMMENT ON COLUMN "columns"."title" IS 'Название колонки.';
COMMENT ON COLUMN "columns"."comment" IS 'Описание или заметка о колонке.';
COMMENT ON COLUMN "columns"."color" IS 'JSON с цветом или палитрой колонки.';
COMMENT ON COLUMN "columns"."position" IS 'JSON с порядком колонки, включая группировку по ключам.';
COMMENT ON COLUMN "columns"."is_deleted" IS 'Флаг мягкого удаления колонки.';
COMMENT ON COLUMN "columns"."status" IS 'JSON со статусом колонки.';
COMMENT ON COLUMN "columns"."visible_for_roles" IS 'Список ролей, которым видна колонка.';
COMMENT ON COLUMN "columns"."title_moderated" IS 'Промодерированная версия названия колонки.';
COMMENT ON COLUMN "columns"."comment_moderated" IS 'Промодерированная версия описания колонки.';
COMMENT ON COLUMN "columns"."title_moderated_at" IS 'Время последней модерации названия колонки.';
COMMENT ON COLUMN "columns"."comment_moderated_at" IS 'Время последней модерации описания колонки.';

COMMENT ON TABLE "column_template" IS 'Переиспользуемые шаблоны колонок.';
COMMENT ON COLUMN "column_template"."id" IS 'Первичный ключ шаблона колонки.';
COMMENT ON COLUMN "column_template"."author_id" IS 'ID автора шаблона колонки.';
COMMENT ON COLUMN "column_template"."name" IS 'Название шаблона колонки.';
COMMENT ON COLUMN "column_template"."who_can_use" IS 'Список пользователей, которым доступен шаблон колонки.';
COMMENT ON COLUMN "column_template"."description" IS 'Описание шаблона колонки.';
COMMENT ON COLUMN "column_template"."comment" IS 'Дополнительный комментарий к шаблону колонки.';
COMMENT ON COLUMN "column_template"."structure" IS 'JSON со структурой колонки и ее визуальными настройками.';
COMMENT ON COLUMN "column_template"."status" IS 'JSON со статусом колонки по умолчанию.';

COMMENT ON TABLE "kanban_task" IS 'Задачи на канбан-досках.';
COMMENT ON COLUMN "kanban_task"."id" IS 'Первичный ключ задачи.';
COMMENT ON COLUMN "kanban_task"."kanban_id" IS 'ID доски, на которой находится задача.';
COMMENT ON COLUMN "kanban_task"."title" IS 'Название задачи.';
COMMENT ON COLUMN "kanban_task"."description" IS 'Основное описание задачи.';
COMMENT ON COLUMN "kanban_task"."performings" IS 'JSON массив с исполнителями или их снимками.';
COMMENT ON COLUMN "kanban_task"."performings_img" IS 'Массив URL или путей к аватарам исполнителей.';
COMMENT ON COLUMN "kanban_task"."is_deleted" IS 'Флаг мягкого удаления задачи.';
COMMENT ON COLUMN "kanban_task"."status" IS 'JSON со статусом, флагами favorite, done, style и прочими атрибутами.';
COMMENT ON COLUMN "kanban_task"."comment" IS 'Дополнительный комментарий к задаче.';
COMMENT ON COLUMN "kanban_task"."visible_for_roles" IS 'Список ролей, которым видна задача.';
COMMENT ON COLUMN "kanban_task"."parent_tasks_id" IS 'Массив ID родительских задач.';
COMMENT ON COLUMN "kanban_task"."priority" IS 'Приоритет задачи.';
COMMENT ON COLUMN "kanban_task"."sprint" IS 'JSON со сведениями о спринте задачи.';
COMMENT ON COLUMN "kanban_task"."difficulty_of_implementation" IS 'Оценка сложности реализации задачи.';
COMMENT ON COLUMN "kanban_task"."color_indication" IS 'Цветовой индикатор задачи.';
COMMENT ON COLUMN "kanban_task"."sub_project_id" IS 'ID дочерней доски или подпроекта, открываемого из задачи.';
COMMENT ON COLUMN "kanban_task"."title_moderated" IS 'Промодерированная версия названия задачи.';
COMMENT ON COLUMN "kanban_task"."description_moderated" IS 'Промодерированная версия описания задачи.';
COMMENT ON COLUMN "kanban_task"."comment_moderated" IS 'Промодерированная версия комментария задачи.';
COMMENT ON COLUMN "kanban_task"."title_moderated_at" IS 'Время последней модерации названия задачи.';
COMMENT ON COLUMN "kanban_task"."description_moderated_at" IS 'Время последней модерации описания задачи.';
COMMENT ON COLUMN "kanban_task"."comment_moderated_at" IS 'Время последней модерации комментария задачи.';

COMMENT ON TABLE "kanban_task_column" IS 'Текущее размещение канбан-задачи по колонкам.';
COMMENT ON COLUMN "kanban_task_column"."id" IS 'ID задачи.';
COMMENT ON COLUMN "kanban_task_column"."column" IS 'ID колонки, в которой сейчас находится задача.';

COMMENT ON TABLE "kanban_task_files" IS 'Метаданные файлов, прикрепленных к канбан-задаче.';
COMMENT ON COLUMN "kanban_task_files"."id" IS 'Первичный ключ файла задачи.';
COMMENT ON COLUMN "kanban_task_files"."kanban_task_id" IS 'ID задачи, к которой прикреплен файл.';
COMMENT ON COLUMN "kanban_task_files"."file_url" IS 'Путь или URL файла задачи в хранилище.';
COMMENT ON COLUMN "kanban_task_files"."file_type" IS 'MIME-тип файла задачи.';
COMMENT ON COLUMN "kanban_task_files"."uploaded_at" IS 'Время загрузки файла задачи.';

COMMENT ON TABLE "kanban_task_time" IS 'Плановые даты задачи.';
COMMENT ON COLUMN "kanban_task_time"."id" IS 'ID задачи.';
COMMENT ON COLUMN "kanban_task_time"."start_date" IS 'Плановая дата начала задачи.';
COMMENT ON COLUMN "kanban_task_time"."end_date" IS 'Плановая дата завершения задачи.';

COMMENT ON TABLE "kanban_task_status" IS 'Справочник текстовых статусов для канбан-задач.';
COMMENT ON COLUMN "kanban_task_status"."id" IS 'ID статуса задачи.';
COMMENT ON COLUMN "kanban_task_status"."status" IS 'Текстовое обозначение статуса канбан-задачи.';

COMMENT ON TABLE "kanban_task_rating" IS 'Агрегированная оценка канбан-задачи.';
COMMENT ON COLUMN "kanban_task_rating"."id" IS 'ID задачи, к которой относится рейтинг.';
COMMENT ON COLUMN "kanban_task_rating"."quanity" IS 'Количество выставленных оценок задачи.';
COMMENT ON COLUMN "kanban_task_rating"."sum" IS 'Сумма всех оценок задачи.';

COMMENT ON TABLE "task_file" IS 'Устаревающая или альтернативная таблица файлов задач.';
COMMENT ON COLUMN "task_file"."id" IS 'Первичный ключ файла.';
COMMENT ON COLUMN "task_file"."task_id" IS 'ID задачи, к которой относится файл.';
COMMENT ON COLUMN "task_file"."file_url" IS 'Путь или URL файла в хранилище.';
COMMENT ON COLUMN "task_file"."file_type" IS 'MIME-тип файла.';
COMMENT ON COLUMN "task_file"."uploaded_at" IS 'Время загрузки файла.';

COMMENT ON TABLE "task_reminder" IS 'Персональные напоминания пользователей по задачам.';
COMMENT ON COLUMN "task_reminder"."id" IS 'Первичный ключ напоминания.';
COMMENT ON COLUMN "task_reminder"."task_id" IS 'ID задачи, по которой будет отправлено напоминание.';
COMMENT ON COLUMN "task_reminder"."user_id" IS 'ID пользователя, которому адресовано напоминание.';
COMMENT ON COLUMN "task_reminder"."frequency" IS 'Частота отправки напоминаний.';
COMMENT ON COLUMN "task_reminder"."next_send" IS 'Следующее время отправки напоминания.';

COMMENT ON TABLE "task_note" IS 'Резерв под заметки по задаче и архитектурные черновики. Сейчас runtime-сценарий почти не задействован.';
COMMENT ON COLUMN "task_note"."id" IS 'Первичный ключ заметки по задаче.';
COMMENT ON COLUMN "task_note"."kanban_task_id" IS 'ID задачи, к которой относится заметка.';
COMMENT ON COLUMN "task_note"."title" IS 'Заголовок заметки.';
COMMENT ON COLUMN "task_note"."content" IS 'Содержимое заметки.';
COMMENT ON COLUMN "task_note"."created_at" IS 'Время создания заметки.';
COMMENT ON COLUMN "task_note"."updated_at" IS 'Время последнего изменения заметки.';
COMMENT ON COLUMN "task_note"."note_type" IS 'Тип заметки, например текст, архитектура или обоснование.';

COMMENT ON TABLE "kano_task" IS 'Kano-анализ задачи.';
COMMENT ON COLUMN "kano_task"."id" IS 'ID Kano-анализа, обычно совпадает с ID задачи.';
COMMENT ON COLUMN "kano_task"."kanban_id" IS 'ID доски, к которой относится анализ.';
COMMENT ON COLUMN "kano_task"."title" IS 'Название записи Kano-анализа.';
COMMENT ON COLUMN "kano_task"."description" IS 'Описание записи Kano-анализа.';
COMMENT ON COLUMN "kano_task"."performing" IS 'Исполнитель в контексте Kano-анализа.';
COMMENT ON COLUMN "kano_task"."performing_img" IS 'Аватар или изображение исполнителя Kano-анализа.';
COMMENT ON COLUMN "kano_task"."is_deleted" IS 'Флаг мягкого удаления записи Kano-анализа.';
COMMENT ON COLUMN "kano_task"."status" IS 'JSON со статусом Kano-анализа.';
COMMENT ON COLUMN "kano_task"."comment" IS 'Комментарий к Kano-оценке.';
COMMENT ON COLUMN "kano_task"."visible_for_roles" IS 'Список ролей, которым доступна запись Kano-анализа.';

COMMENT ON TABLE "kano_task_status" IS 'Справочник текстовых статусов Kano-анализа.';
COMMENT ON COLUMN "kano_task_status"."id" IS 'ID записи Kano-анализа.';
COMMENT ON COLUMN "kano_task_status"."status" IS 'Текстовое состояние Kano-анализа.';

COMMENT ON TABLE "kano_task_rating" IS 'Агрегированная оценка Kano-анализа.';
COMMENT ON COLUMN "kano_task_rating"."id" IS 'ID записи Kano-анализа.';
COMMENT ON COLUMN "kano_task_rating"."quanity" IS 'Количество оценок Kano-анализа.';
COMMENT ON COLUMN "kano_task_rating"."sum" IS 'Сумма оценок Kano-анализа.';

COMMENT ON TABLE "kano_task_column" IS 'Привязка Kano-анализа к колонке.';
COMMENT ON COLUMN "kano_task_column"."id" IS 'ID записи Kano-анализа.';
COMMENT ON COLUMN "kano_task_column"."column" IS 'ID колонки, в которой отражается Kano-анализ.';

COMMENT ON TABLE "moscow_task" IS 'MoSCoW-анализ задачи.';
COMMENT ON COLUMN "moscow_task"."id" IS 'ID MoSCoW-анализа, обычно совпадает с ID задачи.';
COMMENT ON COLUMN "moscow_task"."kanban_id" IS 'ID доски, к которой относится анализ.';
COMMENT ON COLUMN "moscow_task"."title" IS 'Название записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."description" IS 'Описание записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."performing" IS 'Исполнитель в контексте MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."performing_img" IS 'Аватар или изображение исполнителя MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."is_deleted" IS 'Флаг мягкого удаления записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."status" IS 'JSON со статусом MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task"."comment" IS 'Комментарий к MoSCoW-оценке.';
COMMENT ON COLUMN "moscow_task"."visible_for_roles" IS 'Список ролей, которым доступна запись MoSCoW-анализа.';

COMMENT ON TABLE "moscow_task_status" IS 'Справочник текстовых статусов MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_status"."id" IS 'ID записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_status"."status" IS 'Текстовое состояние MoSCoW-анализа.';

COMMENT ON TABLE "moscow_task_rating" IS 'Агрегированная оценка MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_rating"."id" IS 'ID записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_rating"."quanity" IS 'Количество оценок MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_rating"."sum" IS 'Сумма оценок MoSCoW-анализа.';

COMMENT ON TABLE "moscow_task_column" IS 'Привязка MoSCoW-анализа к колонке.';
COMMENT ON COLUMN "moscow_task_column"."id" IS 'ID записи MoSCoW-анализа.';
COMMENT ON COLUMN "moscow_task_column"."column" IS 'ID колонки, в которой отражается MoSCoW-анализ.';

COMMENT ON TABLE "feature_store" IS 'Хранилище вычисленных признаков и аналитических фичей сущностей.';
COMMENT ON COLUMN "feature_store"."id" IS 'Первичный ключ признака.';
COMMENT ON COLUMN "feature_store"."entity_type" IS 'Тип сущности, для которой вычислен признак.';
COMMENT ON COLUMN "feature_store"."entity_id" IS 'ID сущности, для которой вычислен признак.';
COMMENT ON COLUMN "feature_store"."feature_name" IS 'Имя вычисленного признака.';
COMMENT ON COLUMN "feature_store"."feature_value" IS 'JSON со значением признака.';
COMMENT ON COLUMN "feature_store"."timestamp" IS 'Время, когда признак был вычислен.';

COMMENT ON TABLE "architecture_layer" IS 'Справочник архитектурных слоев и категорий, используемых в задачах и рекомендациях шаблонов.';
COMMENT ON COLUMN "architecture_layer"."id" IS 'Первичный ключ архитектурного слоя.';
COMMENT ON COLUMN "architecture_layer"."title" IS 'Название архитектурного слоя.';
COMMENT ON COLUMN "architecture_layer"."description" IS 'Описание слоя и критерии его использования.';
COMMENT ON COLUMN "architecture_layer"."source" IS 'Источник слоя, например custom, togaf или lifecycle.';
COMMENT ON COLUMN "architecture_layer"."position" IS 'Порядок отображения слоя в списках и UI.';

COMMENT ON TABLE "architecture_entry" IS 'Выделенные архитектурные фрагменты из задач, используемые для анализа и рекомендаций.';
COMMENT ON COLUMN "architecture_entry"."id" IS 'Первичный ключ архитектурной записи.';
COMMENT ON COLUMN "architecture_entry"."layer_id" IS 'ID архитектурного слоя, к которому относится запись.';
COMMENT ON COLUMN "architecture_entry"."source_type" IS 'Источник записи, например task_description или task_comment.';
COMMENT ON COLUMN "architecture_entry"."source_id" IS 'ID задачи, из которой выделен архитектурный фрагмент.';
COMMENT ON COLUMN "architecture_entry"."excerpt" IS 'Выделенный текст или краткий архитектурный фрагмент.';
COMMENT ON COLUMN "architecture_entry"."comment" IS 'Комментарий пользователя к архитектурной записи.';
COMMENT ON COLUMN "architecture_entry"."created_at" IS 'Время создания архитектурной записи.';

COMMENT ON TABLE "closure_table" IS 'Резервная таблица иерархии задач и досок для работы с поддеревьями.';
COMMENT ON COLUMN "closure_table"."ancestor_id" IS 'ID родительского узла иерархии.';
COMMENT ON COLUMN "closure_table"."descendant_id" IS 'ID дочернего узла иерархии.';
COMMENT ON COLUMN "closure_table"."ancestor_kanban_id" IS 'ID корневой доски, к которой относится ветка.';
COMMENT ON COLUMN "closure_table"."depth" IS 'Глубина связи между ancestor_id и descendant_id.';
COMMENT ON COLUMN "closure_table"."title" IS 'Кэш названия дочерней сущности для быстрых выборок.';
COMMENT ON COLUMN "closure_table"."description" IS 'Кэш описания дочерней сущности.';
COMMENT ON COLUMN "closure_table"."visible_for_roles" IS 'Кэш ограничений видимости дочерней сущности.';

COMMENT ON TABLE "users" IS 'Локальная проекция пользователей из user-service для доступа, чатов и safe mode.';
COMMENT ON COLUMN "users"."id" IS 'ID пользователя.';
COMMENT ON COLUMN "users"."name" IS 'Отображаемое имя пользователя.';
COMMENT ON COLUMN "users"."avatar_url" IS 'Текущий URL аватара пользователя.';
COMMENT ON COLUMN "users"."email" IS 'Электронная почта пользователя.';
COMMENT ON COLUMN "users"."safe_mode" IS 'Флаг безопасного режима пользователя.';

COMMENT ON TABLE "invitation" IS 'Приглашения пользователей в проекты.';
COMMENT ON COLUMN "invitation"."invitee_id" IS 'ID приглашаемого пользователя.';
COMMENT ON COLUMN "invitation"."inviter_id" IS 'ID пользователя, отправившего приглашение.';
COMMENT ON COLUMN "invitation"."project_id" IS 'ID проекта, в который выдано приглашение.';
COMMENT ON COLUMN "invitation"."access_rights" IS 'JSON с правами доступа, выдаваемыми по приглашению.';
COMMENT ON COLUMN "invitation"."is_active" IS 'Флаг, что приглашение подтверждено и действует.';

COMMENT ON TABLE "invitation_token" IS 'Токены подтверждения проектных приглашений.';
COMMENT ON COLUMN "invitation_token"."invitation_token_pkey" IS 'Первичный ключ записи токена.';
COMMENT ON COLUMN "invitation_token"."invitee_id" IS 'ID приглашаемого пользователя.';
COMMENT ON COLUMN "invitation_token"."inviter_id" IS 'ID пользователя, создавшего приглашение.';
COMMENT ON COLUMN "invitation_token"."project_id" IS 'ID проекта, для которого создан токен.';
COMMENT ON COLUMN "invitation_token"."token" IS 'Одноразовый токен подтверждения приглашения.';
COMMENT ON COLUMN "invitation_token"."confirmed_at" IS 'Время подтверждения приглашения.';
COMMENT ON COLUMN "invitation_token"."created_at" IS 'Время создания токена.';
COMMENT ON COLUMN "invitation_token"."expires_at" IS 'Время истечения срока действия токена.';

COMMENT ON TABLE "chat_link" IS 'Связь project-service сущностей с чатами chat-service.';
COMMENT ON COLUMN "chat_link"."id" IS 'Первичный ключ записи связи.';
COMMENT ON COLUMN "chat_link"."chat_id" IS 'ID чата во внешнем chat-service.';
COMMENT ON COLUMN "chat_link"."chat_type" IS 'Тип чата: project, kanban, task или user.';
COMMENT ON COLUMN "chat_link"."project_id" IS 'ID проекта, в рамках которого существует чат.';
COMMENT ON COLUMN "chat_link"."board_id" IS 'ID доски, если чат относится к доске.';
COMMENT ON COLUMN "chat_link"."task_id" IS 'ID задачи, если чат относится к задаче.';
COMMENT ON COLUMN "chat_link"."created_by" IS 'ID пользователя, создавшего связь с чатом.';
COMMENT ON COLUMN "chat_link"."created_at" IS 'Время создания связи с чатом.';

COMMENT ON TABLE "chat_data_mapping" IS 'Техническое соответствие между локальными chat записями и внешним chat backend.';
COMMENT ON COLUMN "chat_data_mapping"."pg_id" IS 'ID локальной chat записи в PostgreSQL.';
COMMENT ON COLUMN "chat_data_mapping"."external_chat_id" IS 'ID чата во внешнем хранилище сообщений.';
COMMENT ON COLUMN "chat_data_mapping"."external_db_type" IS 'Тип внешнего хранилища, например cassandra.';
COMMENT ON COLUMN "chat_data_mapping"."shard_id" IS 'Идентификатор шарда внешнего chat backend.';
COMMENT ON COLUMN "chat_data_mapping"."link_type" IS 'Тип связи: project_chat, kanban_chat, task_chat или user_chat.';
COMMENT ON COLUMN "chat_data_mapping"."sync_status" IS 'Статус синхронизации локальной и внешней chat записи.';
COMMENT ON COLUMN "chat_data_mapping"."meta" IS 'Дополнительные метаданные синхронизации в JSON.';
COMMENT ON COLUMN "chat_data_mapping"."created_at" IS 'Время создания записи маппинга.';
COMMENT ON COLUMN "chat_data_mapping"."updated_at" IS 'Время последней синхронизации маппинга.';

COMMENT ON TABLE "project_chat_postgres" IS 'PostgreSQL проекция проектного чата для интеграций и быстрых выборок.';
COMMENT ON COLUMN "project_chat_postgres"."project_id" IS 'ID проекта, к которому относится чат.';
COMMENT ON COLUMN "project_chat_postgres"."recent_messages" IS 'JSON с последними сообщениями для превью.';
COMMENT ON COLUMN "project_chat_postgres"."users_data" IS 'JSON массив со снимком участников проектного чата.';
COMMENT ON COLUMN "project_chat_postgres"."ava_url" IS 'URL аватара или обложки проектного чата.';
COMMENT ON COLUMN "project_chat_postgres"."title" IS 'Заголовок проектного чата.';

COMMENT ON TABLE "kanban_chat_postgres" IS 'PostgreSQL проекция чата доски.';
COMMENT ON COLUMN "kanban_chat_postgres"."kanban_id" IS 'ID доски, к которой относится чат.';
COMMENT ON COLUMN "kanban_chat_postgres"."recent_messages" IS 'JSON с последними сообщениями для превью.';
COMMENT ON COLUMN "kanban_chat_postgres"."users_data" IS 'JSON массив со снимком участников чата доски.';
COMMENT ON COLUMN "kanban_chat_postgres"."ava_url" IS 'URL аватара или обложки чата доски.';
COMMENT ON COLUMN "kanban_chat_postgres"."title" IS 'Заголовок чата доски.';

COMMENT ON TABLE "task_chat_postgres" IS 'PostgreSQL проекция task-чата.';
COMMENT ON COLUMN "task_chat_postgres"."task_id" IS 'ID задачи, к которой относится чат.';
COMMENT ON COLUMN "task_chat_postgres"."recent_messages" IS 'JSON с последними сообщениями для превью.';
COMMENT ON COLUMN "task_chat_postgres"."users_data" IS 'JSON массив со снимком участников task-чата.';
COMMENT ON COLUMN "task_chat_postgres"."ava_url" IS 'URL аватара или обложки task-чата.';
COMMENT ON COLUMN "task_chat_postgres"."title" IS 'Заголовок task-чата.';

COMMENT ON TABLE "user_chat_postgres" IS 'PostgreSQL проекция прямых чатов между двумя пользователями в проектном контексте.';
COMMENT ON COLUMN "user_chat_postgres"."id" IS 'Первичный ключ прямого чата.';
COMMENT ON COLUMN "user_chat_postgres"."app_user1_id" IS 'ID первого участника прямого чата.';
COMMENT ON COLUMN "user_chat_postgres"."app_user2_id" IS 'ID второго участника прямого чата.';
COMMENT ON COLUMN "user_chat_postgres"."recent_messages" IS 'JSON с последними сообщениями для превью.';
COMMENT ON COLUMN "user_chat_postgres"."user1_data" IS 'JSON снимок профиля первого участника.';
COMMENT ON COLUMN "user_chat_postgres"."user2_data" IS 'JSON снимок профиля второго участника.';
COMMENT ON COLUMN "user_chat_postgres"."ava_url" IS 'URL аватара для превью прямого чата.';
COMMENT ON COLUMN "user_chat_postgres"."title" IS 'Заголовок прямого чата.';
