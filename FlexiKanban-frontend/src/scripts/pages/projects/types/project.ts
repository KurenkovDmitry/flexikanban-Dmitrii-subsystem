/**
 * @module project/types
 * @description Типы данных для страницы проектов.
 */

import type { DragEndEvent, SensorDescriptor, SensorOptions } from '@dnd-kit/core';
import type {
    Project,
} from '../../../types/project';

export type {
    CreateProjectPayload,
    ListProjectsResponse,
    Project,
    ProjectMemberProfile,
    ProjectSubProjectContext,
    ReorderProjectsRequest,
} from '../../../types/project';

/** Поддерживаемые режимы сортировки на странице проектов. */
export type ProjectSortOrder = 'asc' | 'desc' | 'date-asc' | 'date-desc' | 'none';

/**
 * Интерфейс CreateProjectInput.
 */
export interface CreateProjectInput {
    /** Заголовок или название сущности. */
    title: string;
    /** Текстовое описание сущности. */
    description: string;
    /** Флаг добавления в избранное. */
    favorite: boolean;
    /** Значение поля `task_reminder_frequency`. */
    task_reminder_frequency: string;
    /** Значение поля `avatarFile`. */
    avatarFile?: File;
}

/** Пропсы view-компонента страницы проектов. */
export interface ProjectsViewProps {
    /** Значение поля `favoriteProjects`. */
    favoriteProjects: Project[];
    /** Значение поля `otherProjects`. */
    otherProjects: Project[];
    /** Флаг выполняющейся загрузки. */
    loading: boolean;
    /** Текст ошибки или объект ошибки. */
    error: string | null;
    /** Значение поля `searchQuery`. */
    searchQuery: string;
    /** Значение поля `setSearchQuery`. */
    setSearchQuery: (q: string) => void;
    /** Обработчик открытия выбранного проекта. */
    openProject: (projectId: string) => void;
    /** Значение поля `sortOrder`. */
    sortOrder: ProjectSortOrder;
    /** Значение поля `handleSortChange`. */
    handleSortChange: (order: ProjectSortOrder) => void;
    /** Значение поля `sensors`. */
    sensors: SensorDescriptor<SensorOptions>[];
    /** Значение поля `handleDragEnd`. */
    handleDragEnd: (event: DragEndEvent) => void;
    /** Значение поля `handleDelete`. */
    handleDelete: (id: string) => Promise<void>;
    /** Значение поля `handleInvite`. */
    handleInvite: (projectId: string, email: string) => Promise<void>;
    /** Значение поля `handleUpdateProject`. */
    handleUpdateProject: (id: string, updates: Partial<Project>) => Promise<void>;
    /** Значение поля `handleCreateProject`. */
    handleCreateProject: (data: CreateProjectInput) => Promise<void>;
}
