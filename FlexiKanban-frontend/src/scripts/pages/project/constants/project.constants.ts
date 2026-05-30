/**
 * @module ProjectConstants
 * @description Тексты и константы страницы проекта.
 */

import type { ProjectPageSortOrder } from '../types/projectPage';

/** Показывает плавающую кнопку чата проекта на странице проекта. */
export const PROJECT_CHAT_ENTRY_ENABLED: boolean = false;

/** Тексты страницы проекта. */
export const PROJECT_PAGE_TEXT = {
    /**
     * Формирует заголовок документа для страницы проекта.
     * @param projectTitle - Название проекта
     * @param projectId - Идентификатор проекта
     * @returns Текст `document.title`
     */
    documentTitle: (projectTitle?: string, projectId?: string): string => {
        if (projectTitle) {
            return `Проект «${projectTitle}» - FlexiKanban`;
        }

        if (projectId) {
            return `Проект ${projectId} - FlexiKanban`;
        }

        return 'Проект - FlexiKanban';
    },
    /**
     * Формирует главный заголовок страницы.
     * @param projectTitle - Название проекта
     * @param projectId - Идентификатор проекта
     * @returns Текст заголовка страницы
     */
    title: (projectTitle?: string, projectId?: string): string => (
        projectTitle ? `Проект «${projectTitle}»` : `Проект ${projectId ?? ''}`
    ),
    /** Подпись поля поиска. */
    searchPlaceholder: 'Поиск досок...',
    /** Название секции досок. */
    boardsTitle: 'Доски проекта',
    /** Подпись кнопки создания доски. */
    createBoardButton: 'Новая доска',
    /** Заголовок пустого состояния. */
    emptyBoardsTitle: 'Нет досок',
    /** Описание пустого состояния. */
    emptyBoardsDescription: 'Создайте первую доску, чтобы начать работу над проектом!',
    /** Подпись кнопки сортировки. */
    sortButtonLabel: 'Сортировка досок',
    /** Название проектного чата. */
    chatTitle: 'Чат проекта',
    /** Заголовок секции файлов. */
    filesTitle: 'Файлы проекта',
    /** Тексты меню сортировки. */
    sortMenu: {
        none: 'По умолчанию',
        asc: 'По названию (А-Я)',
        desc: 'По названию (Я-А)',
        'position-asc': 'По порядку проекта',
        'position-desc': 'В обратном порядке',
    } satisfies Record<ProjectPageSortOrder, string>,
};

/** Короткие подписи активной сортировки на кнопке. */
export const PROJECT_PAGE_SORT_BADGE_LABELS: Record<Exclude<ProjectPageSortOrder, 'none'>, string> = {
    asc: 'А-Я',
    desc: 'Я-А',
    'position-asc': 'Порядок',
    'position-desc': 'Обратный',
};
