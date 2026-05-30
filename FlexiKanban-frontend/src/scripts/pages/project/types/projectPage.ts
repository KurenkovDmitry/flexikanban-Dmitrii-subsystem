/**
 * @module TypesProjectpage
 * @description Набор типов и интерфейсов соответствующей части приложения.
 */

/**
 * Реэкспорт типов для страницы детального просмотра проекта.
 * Сохраняет импорты локальными согласно MVP-паттерну.
 */

import { DragEndEvent, SensorDescriptor, SensorOptions } from '@dnd-kit/core';
import type { Board, BoardType } from '../../../types/board';
import type { ProjectFile } from '../../../types/projectFile';
import type { Project } from '../../projects/types/project';
import type { KanbanColumn, KanbanTask } from '../../board/types/board';

export type { Board, BoardType, ProjectFile, Project, KanbanColumn, KanbanTask };

/** Лёгкие данные предпросмотра для карточки доски. */
export interface BoardPreviewData {
    /** Список колонок. */
    columns: Array<{
        /** Уникальный идентификатор сущности. */
        id: string;
        /** Заголовок или название сущности. */
        title: string;
        /** Цветовое представление сущности. */
        color?: string;
    }>;
    /** Значение поля `tasks`. */
    tasks: Array<{
        /** Уникальный идентификатор сущности. */
        id: string;
        /** Идентификатор связанной колонки. */
        column_id: string;
        /** Заголовок или название сущности. */
        title: string;
        /** Значение поля `color_indication`. */
        color_indication?: string;
    }>;
}

/** Допустимые режимы сортировки списка досок на странице проекта. */
export type ProjectPageSortOrder = 'none' | 'asc' | 'desc' | 'position-asc' | 'position-desc';

/** Пропсы view-компонента страницы проекта */
export interface ProjectPageViewProps {
    /** Список досок. */
    boards: Board[];
    /** Значение поля `getBoardPreview`. */
    getBoardPreview: (boardId: string) => BoardPreviewData | undefined;
    /** Список связанных файлов. */
    files: ProjectFile[];
    /** Флаг фоновой загрузки файлов проекта. */
    filesLoading: boolean;
    /** Значение поля `project`. */
    project: Project | null;
    /** Флаг выполняющейся загрузки. */
    loading: boolean;
    /** Текст ошибки или объект ошибки. */
    error: string | null;
    /** Значение поля `searchQuery`. */
    searchQuery: string;
    /** Значение поля `setSearchQuery`. */
    setSearchQuery: (query: string) => void;
    /** Значение поля `sortOrder`. */
    sortOrder: ProjectPageSortOrder;
    /** Значение поля `setSortOrder`. */
    setSortOrder: (order: ProjectPageSortOrder) => void;
    /** Значение поля `sensors`. */
    sensors: SensorDescriptor<SensorOptions>[];
    /** Значение поля `projectId`. */
    projectId: string | undefined;
    /** Значение поля `handleReorderBoards`. */
    handleReorderBoards: (event: DragEndEvent) => void;
    /** Значение поля `handleDeleteBoard`. */
    handleDeleteBoard: (boardId: string) => Promise<void>;
    /** Значение поля `handleUpdateBoard`. */
    handleUpdateBoard: (boardId: string, updates: Partial<Board>) => Promise<void>;
    /** Значение поля `handleUploadFile`. */
    handleUploadFile: (file: File) => void;
    /** Значение поля `handleDeleteFile`. */
    handleDeleteFile: (fileId: string) => void;
    /** Значение поля `handleDownloadFile`. */
    handleDownloadFile: (fileId: string) => void;
    /** Значение поля `handleCreateBoard`. */
    handleCreateBoard: (boardData: Partial<Board>) => Promise<void>;
    /** Значение поля `isCreateModalOpen`. */
    isCreateModalOpen: boolean;
    /** Значение поля `openCreateModal`. */
    openCreateModal: () => void;
    /** Значение поля `closeCreateModal`. */
    closeCreateModal: () => void;
    /** Значение поля `handleGoBack`. */
    handleGoBack: () => void;
    /** Значение поля `handleOpenBoard`. */
    handleOpenBoard: (boardId: string) => void;
}
