/**
 * @module ProjectsSubprojectResolver
 * @description Утилиты для фонового определения связей подпроектов на странице проектов.
 */

import { boardsApi } from '../../../api/boards';
import { tasksApi } from '../../../api/tasks';
import { Board } from '../../../types/board';
import { KanbanTask } from '../../board/types/board';
import { Project, ProjectSubProjectContext } from '../types/project';

const MAX_PARALLEL_PROJECT_SCANS = 2;
const TASKS_PAGE_SIZE = 200;

/** Параметры фонового резолвера подпроектов. */
interface ResolveProjectSubProjectsOptions {
    /** Список проектов, отображаемых на странице. */
    projects: Project[];
    /** Признак, что резолвер больше неактуален и должен остановиться. */
    isCancelled: () => boolean;
    /** Коллбэк для инкрементального применения найденных связей. */
    onRelationsDiscovered: (relations: Map<string, ProjectSubProjectContext>) => void;
}

/**
 * Фоново строит индекс подпроектов через прямые связи задач на досках.
 * @param options - Параметры выполнения резолвера
 */
export const resolveProjectSubProjects = async ({
    projects,
    isCancelled,
    onRelationsDiscovered,
}: ResolveProjectSubProjectsOptions): Promise<void> => {
    if (projects.length === 0 || isCancelled()) {
        return;
    }

    const knownProjectIds = new Set(projects.map((project) => project.id));
    const resolvedRelations = new Map<string, ProjectSubProjectContext>();
    let nextProjectIndex = 0;

    const workerCount = Math.min(MAX_PARALLEL_PROJECT_SCANS, projects.length);
    const workers = Array.from({ length: workerCount }, async () => {
        while (!isCancelled()) {
            const project = projects[nextProjectIndex];
            nextProjectIndex += 1;

            if (!project) {
                return;
            }

            await scanProjectForSubProjects({
                project,
                knownProjectIds,
                resolvedRelations,
                isCancelled,
                onRelationsDiscovered,
            });

            await yieldToMainThread();
        }
    });

    await Promise.all(workers);
};

/** Параметры сканирования одного проекта. */
interface ScanProjectForSubProjectsOptions {
    /** Проект, внутри которого нужно просканировать доски. */
    project: Project;
    /** Все ID проектов, видимых на странице. */
    knownProjectIds: Set<string>;
    /** Уже найденные связи подпроектов. */
    resolvedRelations: Map<string, ProjectSubProjectContext>;
    /** Признак отмены фоновой задачи. */
    isCancelled: () => boolean;
    /** Коллбэк для инкрементального применения найденных связей. */
    onRelationsDiscovered: (relations: Map<string, ProjectSubProjectContext>) => void;
}

/**
 * Сканирует один проект и постепенно публикует найденные связи подпроектов.
 * @param options - Параметры сканирования проекта
 */
const scanProjectForSubProjects = async ({
    project,
    knownProjectIds,
    resolvedRelations,
    isCancelled,
    onRelationsDiscovered,
}: ScanProjectForSubProjectsOptions): Promise<void> => {
    try {
        const response = await boardsApi.getAll(project.id);
        const boards = Array.isArray(response.boards) ? response.boards : [];

        for (const board of boards) {
            if (isCancelled()) {
                return;
            }

            await scanBoardForSubProjects({
                project,
                board,
                knownProjectIds,
                resolvedRelations,
                isCancelled,
                onRelationsDiscovered,
            });
        }
    } catch (error) {
        // Ошибки фонового обогащения не должны ломать основную страницу проектов.
        console.warn('Не удалось определить подпроекты для проекта', project.id, error);
    }
};

/** Параметры сканирования одной доски. */
interface ScanBoardForSubProjectsOptions {
    /** Проект, которому принадлежит доска. */
    project: Project;
    /** Текущая сканируемая доска. */
    board: Board;
    /** Все ID проектов, отображаемых на странице. */
    knownProjectIds: Set<string>;
    /** Уже найденные связи подпроектов. */
    resolvedRelations: Map<string, ProjectSubProjectContext>;
    /** Признак отмены фоновой задачи. */
    isCancelled: () => boolean;
    /** Коллбэк для инкрементального применения найденных связей. */
    onRelationsDiscovered: (relations: Map<string, ProjectSubProjectContext>) => void;
}

/**
 * Постранично обходит задачи доски и извлекает из них прямые связи подпроектов.
 * @param options - Параметры сканирования доски
 */
const scanBoardForSubProjects = async ({
    project,
    board,
    knownProjectIds,
    resolvedRelations,
    isCancelled,
    onRelationsDiscovered,
}: ScanBoardForSubProjectsOptions): Promise<void> => {
    let offset = 0;

    while (!isCancelled()) {
        const response = await tasksApi.searchTasks(project.id, board.id, {
            offset,
            limit: TASKS_PAGE_SIZE,
        });
        const tasks = Array.isArray(response.tasks) ? response.tasks : [];
        const total = typeof response.total === 'number' ? response.total : 0;

        const discoveredRelations = extractSubProjectRelations({
            tasks,
            defaultProject: project,
            defaultBoard: board,
            knownProjectIds,
            resolvedRelations,
        });

        if (discoveredRelations.size > 0) {
            discoveredRelations.forEach((relation, subProjectId) => {
                resolvedRelations.set(subProjectId, relation);
            });
            onRelationsDiscovered(discoveredRelations);
        }

        offset += tasks.length;

        if (tasks.length === 0 || offset >= total) {
            return;
        }

        await yieldToMainThread();
    }
};

/** Параметры извлечения связей подпроектов из найденных задач. */
interface ExtractSubProjectRelationsOptions {
    /** Найденные задачи текущей доски. */
    tasks: KanbanTask[];
    /** Проект, от которого был запущен поиск. */
    defaultProject: Project;
    /** Доска, от которой был запущен поиск. */
    defaultBoard: Board;
    /** Все ID проектов, которые сейчас отображаются пользователю. */
    knownProjectIds: Set<string>;
    /** Уже найденные связи подпроектов. */
    resolvedRelations: Map<string, ProjectSubProjectContext>;
}

/**
 * Извлекает связи подпроектов из набора задач конкретной доски.
 * @param options - Параметры извлечения
 * @returns Карта найденных связей `sub_project_id -> контекст`
 */
const extractSubProjectRelations = ({
    tasks,
    defaultProject,
    defaultBoard,
    knownProjectIds,
    resolvedRelations,
}: ExtractSubProjectRelationsOptions): Map<string, ProjectSubProjectContext> => {
    const nextRelations = new Map<string, ProjectSubProjectContext>();

    for (const task of tasks) {
        const subProjectId = task.sub_project_id;
        if (!subProjectId || resolvedRelations.has(subProjectId) || nextRelations.has(subProjectId)) {
            continue;
        }

        if (!knownProjectIds.has(subProjectId)) {
            continue;
        }

        if (!task.id || !task.title) {
            continue;
        }

        nextRelations.set(subProjectId, {
            parent_project_id: defaultProject.id,
            parent_project_title: defaultProject.title,
            parent_board_id: defaultBoard.id,
            parent_board_title: defaultBoard.title,
            parent_task_id: task.id,
            parent_task_title: task.title,
        });
    }

    return nextRelations;
};

/**
 * Отдает управление главному потоку между итерациями фонового сканирования.
 */
const yieldToMainThread = async (): Promise<void> => {
    await new Promise<void>((resolve) => {
        window.setTimeout(resolve, 0);
    });
};
