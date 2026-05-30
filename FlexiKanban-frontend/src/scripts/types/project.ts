/**
 * @module project
 * @description Общие доменные типы проекта, используемые в API-слое и экранах.
 */

import type { ProjectFile } from './projectFile';

/** Контекст, который объясняет, к какой задаче привязан подпроект. */
export interface ProjectSubProjectContext {
    /** Идентификатор родительского проекта, в задаче которого создан подпроект. */
    parent_project_id: string;
    /** Название родительского проекта. */
    parent_project_title: string;
    /** Идентификатор родительской доски. */
    parent_board_id: string;
    /** Название родительской доски. */
    parent_board_title: string;
    /** Идентификатор задачи, породившей подпроект. */
    parent_task_id: string;
    /** Название задачи, породившей подпроект. */
    parent_task_title: string;
}

/** Проект — основная единица организации работы в FlexiKanban. */
export interface Project {
    /** Уникальный идентификатор сущности. */
    id: string;
    /** Заголовок или название сущности. */
    title: string;
    /** Идентификатор пользователя, связанного с сущностью. */
    user_id?: string;
    /** Позиция элемента в отсортированном списке. */
    position?: number;
    /** Флаг добавления в избранное. */
    favorite?: boolean;
    /** Значение поля `is_deleted`. */
    is_deleted?: boolean;
    /** Текстовый комментарий или пояснение. */
    comment?: string;
    /** Произвольные настройки стиля доски. */
    board_style?: Record<string, unknown>;
    /** Значение поля `task_reminder_frequency`. */
    task_reminder_frequency?: string;
    /** Значение поля `task_reminder_next_send`. */
    task_reminder_next_send?: string;
    /** Список ролей, которым доступна сущность. */
    visible_for_roles?: string[];
    /** URL аватара проекта (backend: avatar_url). */
    avatar_url?: string;
    /** Задачи, срок которых близок. */
    due_soon_tasks?: number;
    /** Значение поля `due_soon_tasks_with_subprojects`. */
    due_soon_tasks_with_subprojects?: number;
    /** Просроченные задачи. */
    overdue_tasks?: number;
    /** Значение поля `overdue_tasks_with_subprojects`. */
    overdue_tasks_with_subprojects?: number;
    /** Файлы проекта. */
    files?: ProjectFile[];
    /** Значение поля `access_level`. */
    access_level?: string;
    /** Значение поля `columns_count`. */
    columns_count?: number;
    /** Идентификатор, связанный с полем `owner_id`. */
    owner_id?: string;
    /** Идентификатор родительской сущности. */
    parent_id?: string;
    /** Значение поля `sub_projects_count`. */
    sub_projects_count?: number;
    /** Дата и время создания сущности. */
    created_at?: string;
    /** Иконка или ссылка на нее. */
    /** @deprecated Legacy-поле старого контракта. Для текущего аватара проекта используй `avatar_url`. */
    icon?: string;
    /** UI-контекст связи подпроекта с задачей, доской и проектом. */
    subproject_context?: ProjectSubProjectContext;
}

/** Ответ при получении списка проектов. */
export interface ListProjectsResponse {
    /** Список проектов. */
    projects: Project[];
    /** Общее количество элементов в выборке. */
    total: number;
}

/** Запрос на изменение порядка проектов. */
export interface ReorderProjectsRequest {
    /** Список идентификаторов, связанный с полем `project_ids`. */
    project_ids: string[];
    /** Идентификатор пользователя, связанного с сущностью. */
    user_id?: string;
}

/** Параметры создания проекта, отправляемые на backend. */
export interface CreateProjectPayload {
    /** Заголовок или название сущности. */
    title: string;
    /** Текстовый комментарий или пояснение. */
    comment?: string;
    /** Флаг добавления в избранное. */
    favorite?: boolean;
    /** Значение поля `task_reminder_frequency`. */
    task_reminder_frequency?: string;
}

/** Краткий профиль участника/владельца проекта. */
export interface ProjectMemberProfile {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Отображаемое имя пользователя. */
    display_name: string;
    /** URL аватара пользователя. */
    avatar_url?: string;
    /** Email пользователя. */
    email?: string;
}
