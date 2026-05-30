/**
 * @module NotificationScopeOptionsApi
 * @description Собирает человекочитаемые варианты объектов для индивидуальных правил уведомлений.
 */

import { boardsApi } from '../../../api/boards';
import { tasksApi } from '../../../api/tasks';
import type { Board } from '../../../types/board';
import type { NotificationScopeType } from '../../../types/notifications';
import type { Project } from '../../../types/project';
import type { KanbanTask } from '../../../types/task';
import { columnsApi } from '../../board/api/columnsApi';
import type { KanbanColumn } from '../../board/types/board';
import { projectsApi } from '../../projects/api/projects';
import type { ProfileNotificationScopeOption } from '../types/profile';

const TASK_PAGE_LIMIT = 100;
const TASK_PAGE_GUARD = 20;

/** Контекст проекта для построения подписи в селекте. */
interface ProjectContext {
    /** Проект из project-service. */
    project: Project;
    /** Название проекта для UI. */
    projectTitle: string;
}

/** Контекст доски с родительским проектом. */
interface BoardContext extends ProjectContext {
    /** Доска проекта. */
    board: Board;
    /** Название доски для UI. */
    boardTitle: string;
}

/** Контекст колонки с родительской доской и проектом. */
interface ColumnContext extends BoardContext {
    /** Колонка доски. */
    column: KanbanColumn;
    /** Название колонки для UI. */
    columnTitle: string;
}

/** Контекст задачи с полной родительской цепочкой. */
interface TaskContext extends BoardContext {
    /** Задача доски. */
    task: KanbanTask;
    /** Название задачи для UI. */
    taskTitle: string;
    /** Название родительской колонки для UI. */
    columnTitle: string;
}

/**
 * Возвращает fallback-название, если backend прислал пустой заголовок.
 * @param title - Заголовок объекта из API
 * @param fallback - Подпись по умолчанию
 * @returns Непустая строка для интерфейса
 */
const getDisplayTitle = (title: string | undefined, fallback: string): string => {
    const normalizedTitle = title?.trim();

    return normalizedTitle || fallback;
};

/**
 * Забирает успешные группы из Promise.allSettled, чтобы сбой одного проекта не ломал весь список.
 * @param results - Результаты параллельной загрузки групп объектов
 * @returns Плоский список успешно загруженных объектов
 */
const collectSettledGroups = <T>(results: PromiseSettledResult<T[]>[]): T[] => (
    results.flatMap((result) => (result.status === 'fulfilled' ? result.value : []))
);

/**
 * Загружает доступные пользователю проекты.
 * @returns Контексты проектов для селекта правил
 */
const loadProjectContexts = async (): Promise<ProjectContext[]> => {
    const response = await projectsApi.getAll();
    const projects = Array.isArray(response.projects) ? response.projects : [];

    return projects
        .filter((project) => !project.is_deleted)
        .map((project) => ({
            project,
            projectTitle: getDisplayTitle(project.title, 'Проект без названия'),
        }));
};

/**
 * Загружает доски всех доступных проектов.
 * @returns Контексты досок с названиями родительских проектов
 */
const loadBoardContexts = async (): Promise<BoardContext[]> => {
    const projectContexts = await loadProjectContexts();
    const settledBoards = await Promise.allSettled(
        projectContexts.map(async (projectContext) => {
            const response = await boardsApi.getAll(projectContext.project.id);

            return response.boards
                .filter((board) => !board.is_deleted)
                .map((board) => ({
                    ...projectContext,
                    board,
                    boardTitle: getDisplayTitle(board.title, 'Доска без названия'),
                }));
        }),
    );

    return collectSettledGroups(settledBoards);
};

/**
 * Загружает колонки всех досок.
 * @returns Контексты колонок с названиями досок и проектов
 */
const loadColumnContexts = async (): Promise<ColumnContext[]> => {
    const boardContexts = await loadBoardContexts();
    const settledColumns = await Promise.allSettled(
        boardContexts.map(async (boardContext) => {
            const response = await columnsApi.getColumns(boardContext.project.id, boardContext.board.id);
            const columns = Array.isArray(response.columns) ? response.columns : [];

            return columns
                .filter((column) => !column.is_deleted)
                .map((column) => ({
                    ...boardContext,
                    column,
                    columnTitle: getDisplayTitle(column.title, 'Колонка без названия'),
                }));
        }),
    );

    return collectSettledGroups(settledColumns);
};

/**
 * Загружает все задачи доски постранично через существующий search endpoint.
 * @param projectId - Идентификатор проекта
 * @param boardId - Идентификатор доски
 * @returns Список задач доски
 */
const loadBoardTasks = async (projectId: string, boardId: string): Promise<KanbanTask[]> => {
    const tasks: KanbanTask[] = [];
    let offset = 0;

    for (let page = 0; page < TASK_PAGE_GUARD; page += 1) {
        const response = await tasksApi.searchTasks(projectId, boardId, {
            limit: TASK_PAGE_LIMIT,
            offset,
        });
        const nextTasks = response.tasks.filter((task) => !task.is_deleted);

        tasks.push(...nextTasks);

        if (
            response.tasks.length === 0
            || response.tasks.length < TASK_PAGE_LIMIT
            || tasks.length >= response.total
        ) {
            break;
        }

        offset += response.tasks.length;
    }

    return tasks;
};

/**
 * Загружает задачи всех досок вместе с названиями родительских колонок.
 * @returns Контексты задач с полной родительской иерархией
 */
const loadTaskContexts = async (): Promise<TaskContext[]> => {
    const boardContexts = await loadBoardContexts();
    const settledTasks = await Promise.allSettled(
        boardContexts.map(async (boardContext) => {
            const [columnsResponse, tasks] = await Promise.all([
                columnsApi.getColumns(boardContext.project.id, boardContext.board.id),
                loadBoardTasks(boardContext.project.id, boardContext.board.id),
            ]);
            const columns = Array.isArray(columnsResponse.columns) ? columnsResponse.columns : [];
            const columnsById = new Map(
                columns.map((column) => [
                    column.id,
                    getDisplayTitle(column.title, 'Колонка без названия'),
                ]),
            );

            return tasks.map((task) => ({
                ...boardContext,
                task,
                taskTitle: getDisplayTitle(task.title, 'Задача без названия'),
                columnTitle: columnsById.get(task.column_id) ?? 'Колонка не найдена',
            }));
        }),
    );

    return collectSettledGroups(settledTasks);
};

/**
 * Преобразует проект в вариант селекта индивидуального правила.
 * @param context - Контекст проекта
 * @returns Опция выбора проекта
 */
const toProjectOption = (context: ProjectContext): ProfileNotificationScopeOption => ({
    id: context.project.id,
    scopeType: 'project',
    label: context.projectTitle,
    description: 'Проект',
});

/**
 * Преобразует доску в вариант селекта индивидуального правила.
 * @param context - Контекст доски
 * @returns Опция выбора доски
 */
const toBoardOption = (context: BoardContext): ProfileNotificationScopeOption => ({
    id: context.board.id,
    scopeType: 'board',
    label: context.boardTitle,
    description: `Проект: ${context.projectTitle}`,
});

/**
 * Преобразует колонку в вариант селекта индивидуального правила.
 * @param context - Контекст колонки
 * @returns Опция выбора колонки
 */
const toColumnOption = (context: ColumnContext): ProfileNotificationScopeOption => ({
    id: context.column.id,
    scopeType: 'column',
    label: context.columnTitle,
    description: `Доска: ${context.boardTitle} · Проект: ${context.projectTitle}`,
});

/**
 * Преобразует задачу в вариант селекта индивидуального правила.
 * @param context - Контекст задачи
 * @returns Опция выбора задачи
 */
const toTaskOption = (context: TaskContext): ProfileNotificationScopeOption => ({
    id: context.task.id,
    scopeType: 'task',
    label: context.taskTitle,
    description: `Колонка: ${context.columnTitle} · Доска: ${context.boardTitle} · Проект: ${context.projectTitle}`,
});

/**
 * API-помощник для списков объектов, доступных в индивидуальных правилах notification-service.
 */
export const notificationScopeOptionsApi = {
    /**
     * Загружает варианты выбора для заданного уровня правила.
     * @param scopeType - Уровень индивидуального правила
     * @returns Список человекочитаемых объектов с родительскими подписями
     */
    getOptions: async (scopeType: NotificationScopeType): Promise<ProfileNotificationScopeOption[]> => {
        if (scopeType === 'project') {
            const contexts = await loadProjectContexts();
            return contexts.map(toProjectOption);
        }

        if (scopeType === 'board') {
            const contexts = await loadBoardContexts();
            return contexts.map(toBoardOption);
        }

        if (scopeType === 'column') {
            const contexts = await loadColumnContexts();
            return contexts.map(toColumnOption);
        }

        const contexts = await loadTaskContexts();
        return contexts.map(toTaskOption);
    },
};
