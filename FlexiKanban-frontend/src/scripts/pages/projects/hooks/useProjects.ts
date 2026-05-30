/**
 * @module HooksUseprojects
 * @description Хук с логикой состояния и поведения страницы проектов.
 */

import { useState, useEffect, useMemo, useCallback, useRef } from 'react';
import { DragEndEvent, useSensor, useSensors, PointerSensor, KeyboardSensor } from '@dnd-kit/core';
import { arrayMove, sortableKeyboardCoordinates } from '@dnd-kit/sortable';

import { CreateProjectInput, Project, ProjectSubProjectContext } from '../types/project';
import type { ProjectSortOrder } from '../types/project';
import { projectsApi } from '../api/projects';
import { projectInvitationsApi } from '../../../api/projectInvitations';
import { useToast } from '../../../context/useToast';
import { useLocationFlashToast } from '../../../hooks/useLocationFlashToast';
import { resolveProjectSubProjects } from '../utils/subprojectResolver';
import { PROJECTS_PAGE_TEXT } from '../constants/projects.constants';

/**
 * Сравнивает два контекста подпроекта по значимым полям.
 * @param left - Первый контекст
 * @param right - Второй контекст
 * @returns `true`, если контексты описывают одну и ту же связь
 */
const isSameSubProjectContext = (
    left?: ProjectSubProjectContext,
    right?: ProjectSubProjectContext
): boolean => (
    left?.parent_project_id === right?.parent_project_id
    && left?.parent_project_title === right?.parent_project_title
    && left?.parent_board_id === right?.parent_board_id
    && left?.parent_board_title === right?.parent_board_title
    && left?.parent_task_id === right?.parent_task_id
    && left?.parent_task_title === right?.parent_task_title
);

/**
 * Инкрементально применяет найденные связи подпроектов к текущему списку проектов.
 * @param items - Текущий список проектов
 * @param relations - Найденные связи `projectId -> контекст подпроекта`
 * @returns Обновленный список проектов
 */
const applySubProjectRelations = (
    items: Project[],
    relations: Map<string, ProjectSubProjectContext>
): Project[] => {
    let hasChanges = false;

    const nextItems = items.map((project) => {
        const relation = relations.get(project.id);
        if (!relation || isSameSubProjectContext(project.subproject_context, relation)) {
            return project;
        }

        hasChanges = true;
        return {
            ...project,
            subproject_context: relation,
        };
    });

    return hasChanges ? nextItems : items;
};

/**
 * Сохраняет UI-обогащение проекта при локальном обновлении записи.
 * @param previousProject - Текущая версия проекта в состоянии
 * @param nextProject - Новая версия проекта из API
 * @returns Объединенная версия проекта
 */
const mergeProjectUiState = (previousProject: Project, nextProject: Project): Project => ({
    ...nextProject,
    subproject_context: nextProject.subproject_context ?? previousProject.subproject_context,
});

/**
 * Presenter-хук страницы проектов.
 * Управляет списком проектов, фильтрацией, сортировкой и drag-and-drop перестановкой.
 * Дополнительно в фоне определяет, какие проекты являются подпроектами задач.
 * @returns Набор данных и обработчиков для view-слоя страницы проектов
 */
export const useProjectsPresenter = () => {
    const [projects, setProjects] = useState<Project[]>([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);
    const [searchQuery, setSearchQuery] = useState('');
    const [sortOrder, setSortOrder] = useState<ProjectSortOrder>('none');
    const { addToast } = useToast();
    const requestVersionRef = useRef(0);

    useLocationFlashToast('success');

    useEffect(() => {
        document.title = PROJECTS_PAGE_TEXT.documentTitle;
    }, []);

    const sensors = useSensors(
        useSensor(PointerSensor),
        useSensor(KeyboardSensor, {
            coordinateGetter: sortableKeyboardCoordinates,
        })
    );

    /**
     * Загружает основной список проектов и запускает фоновое обогащение подпроектами.
     */
    const fetchProjects = useCallback(async () => {
        const currentRequestVersion = requestVersionRef.current + 1;
        requestVersionRef.current = currentRequestVersion;

        try {
            setLoading(true);
            setError(null);

            const data = await projectsApi.getAll();
            if (requestVersionRef.current !== currentRequestVersion) {
                return;
            }

            // Сортируем проекты по позиции от backend и показываем их сразу.
            const rawProjects = Array.isArray(data.projects) ? data.projects : [];
            const sortedByPosition = [...rawProjects].sort(
                (a, b) => (a.position ?? Infinity) - (b.position ?? Infinity)
            );

            setProjects(sortedByPosition);
            setLoading(false);

            // После первого рендера в фоне строим индекс подпроектов без блокировки страницы.
            window.setTimeout(() => {
                void resolveProjectSubProjects({
                    projects: sortedByPosition,
                    isCancelled: () => requestVersionRef.current !== currentRequestVersion,
                    onRelationsDiscovered: (relations) => {
                        if (requestVersionRef.current !== currentRequestVersion) {
                            return;
                        }

                        setProjects((prev) => applySubProjectRelations(prev, relations));
                    },
                });
            }, 0);
        } catch (err) {
            setError(PROJECTS_PAGE_TEXT.errorFallback);
            console.error(err);
            setLoading(false);
        }
    }, []);

    useEffect(() => {
        void fetchProjects();

        return () => {
            requestVersionRef.current += 1;
        };
    }, [fetchProjects]);

    /**
     * Обрабатывает завершение drag-and-drop проекта.
     * @param event - Событие завершения перетаскивания
     */
    const handleDragEnd = async (event: DragEndEvent) => {
        const { active, over } = event;

        if (sortOrder !== 'none') return;
        if (!over) return;
        if (active.id === over.id) return;

        const activeProject = projects.find((project) => project.id === active.id);
        const overProject = projects.find((project) => project.id === over.id);

        if (!activeProject || !overProject) return;

        if (activeProject.favorite !== overProject.favorite) {
            const newFavoriteStatus = overProject.favorite;

            setProjects((items) => items.map((project) => (
                project.id === active.id
                    ? { ...project, favorite: newFavoriteStatus }
                    : project
            )));

            try {
                await projectsApi.update(active.id as string, { favorite: newFavoriteStatus });
                const message = newFavoriteStatus
                    ? 'Проект добавлен в избранное'
                    : 'Проект удален из избранного';
                addToast(message, 'success');
            } catch (err) {
                console.error('Ошибка обновления статуса избранного', err);
                addToast('Не удалось обновить статус проекта', 'error');
                void fetchProjects();
            }
            return;
        }

        setProjects((items) => {
            const oldIndex = items.findIndex((project) => project.id === active.id);
            const newIndex = items.findIndex((project) => project.id === over.id);
            const nextItems = arrayMove(items, oldIndex, newIndex);
            const ids = nextItems.map((project) => project.id);

            projectsApi.reorder(ids).catch((err) => {
                console.error('Ошибка изменения порядка. Payload IDs:', ids, err);
                addToast('Не удалось изменить порядок', 'error');
                void fetchProjects();
            });

            return nextItems;
        });
    };

    /**
     * Удаляет проект.
     * @param id - Идентификатор проекта
     */
    const handleDelete = async (id: string) => {
        try {
            await projectsApi.delete(id);
            setProjects((prev) => prev.filter((project) => project.id !== id));
            addToast('Проект успешно удален', 'success');
        } catch (err) {
            console.error(err);
            addToast('Не удалось удалить проект', 'error');
        }
    };

    /**
     * Отправляет приглашение участнику проекта.
     * @param projectId - Идентификатор проекта
     * @param email - Email приглашенного пользователя
     */
    const handleInvite = async (projectId: string, email: string) => {
        await projectInvitationsApi.invite(projectId, email);
        addToast(`Приглашение отправлено на ${email}`, 'success');
    };

    /**
     * Обновляет проект и сохраняет UI-контекст подпроекта.
     * @param id - Идентификатор проекта
     * @param updates - Изменяемые поля
     */
    const handleUpdateProject = async (id: string, updates: Partial<Project>) => {
        try {
            const { avatar_url: nextAvatarUrl, ...serverUpdates } = updates;
            const updated = await projectsApi.update(id, serverUpdates);
            setProjects((prev) => prev.map((project) => (
                project.id === id
                    ? mergeProjectUiState(project, {
                        ...updated,
                        avatar_url: nextAvatarUrl ?? updated.avatar_url,
                    })
                    : project
            )));
            addToast('Проект успешно обновлен', 'success');
        } catch (err) {
            console.error(err);
            addToast('Не удалось обновить проект', 'error');
            throw err;
        }
    };

    /**
     * Меняет активный вариант сортировки.
     * @param order - Новый режим сортировки
     */
    const handleSortChange = (order: ProjectSortOrder) => {
        setSortOrder(order);
    };

    /**
     * Создает новый проект и перезагружает список.
     * @param data - Данные нового проекта
     */
    const handleCreateProject = async (data: CreateProjectInput) => {
        try {
            const projectData = {
                title: data.title,
                comment: data.description,
                favorite: data.favorite,
                task_reminder_frequency: data.task_reminder_frequency,
            };

            const newProject = await projectsApi.create(projectData);

            if (data.avatarFile) {
                await projectsApi.uploadAvatar(newProject.id, data.avatarFile);
            }

            void fetchProjects();
            addToast('Проект успешно создан', 'success');
        } catch (err) {
            console.error(err);
            addToast('Не удалось создать проект', 'error');
        }
    };

    /** Фильтрует и сортирует массив проектов по текущим searchQuery и sortOrder. */
    const processProjects = useCallback((items: Project[]) => {
        const filtered = items.filter((project) => (
            project.title.toLowerCase().includes(searchQuery.toLowerCase())
        ));

        return [...filtered].sort((left, right) => {
            if (sortOrder === 'none') return 0;

            if (sortOrder === 'asc' || sortOrder === 'desc') {
                const isLatin = (value: string) => /^[a-zA-Z]/.test(value);
                const leftIsLatin = isLatin(left.title);
                const rightIsLatin = isLatin(right.title);

                if (leftIsLatin && !rightIsLatin) return -1;
                if (!leftIsLatin && rightIsLatin) return 1;

                return sortOrder === 'asc'
                    ? left.title.localeCompare(right.title)
                    : right.title.localeCompare(left.title);
            }

            if (sortOrder === 'date-asc') {
                return new Date(left.created_at || 0).getTime() - new Date(right.created_at || 0).getTime();
            }

            if (sortOrder === 'date-desc') {
                return new Date(right.created_at || 0).getTime() - new Date(left.created_at || 0).getTime();
            }

            return 0;
        });
    }, [searchQuery, sortOrder]);

    // Мемоизированные списки пересчитываются только при изменении проектов, поиска или сортировки.
    const sortedFavoriteProjects = useMemo(
        () => processProjects(projects.filter((project) => project.favorite)),
        [projects, processProjects]
    );

    const sortedOtherProjects = useMemo(
        () => processProjects(projects.filter((project) => !project.favorite)),
        [projects, processProjects]
    );

    return {
        favoriteProjects: sortedFavoriteProjects,
        otherProjects: sortedOtherProjects,
        loading,
        error,
        searchQuery,
        setSearchQuery,
        sortOrder,
        handleSortChange,
        sensors,
        handleDragEnd,
        handleDelete,
        handleInvite,
        handleUpdateProject,
        handleCreateProject,
    };
};
