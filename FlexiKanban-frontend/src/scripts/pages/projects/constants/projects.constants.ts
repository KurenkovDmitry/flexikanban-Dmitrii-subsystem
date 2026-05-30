/**
 * @module ProjectsConstants
 * @description Статический контент и UI-константы страницы проектов.
 */

import type { ProjectSortOrder } from '../types/project';

/** Тексты страницы проектов и связанных локальных блоков. */
export const PROJECTS_PAGE_TEXT = {
    documentTitle: 'Мои проекты - FlexiKanban',
    title: 'Мои Проекты',
    searchPlaceholder: 'Поиск проектов...',
    errorFallback: 'Не удалось загрузить проекты',
    favoritesSectionTitle: 'Избранные проекты',
    mainSectionTitle: 'Основные проекты',
    emptyState: 'Проекты не найдены.',
    sortDefaultLabel: 'По умолчанию',
    sortButtonLabel: 'Сортировка проектов',
    floatingCreateLabel: 'Создать проект',
    sortMenu: {
        none: 'По умолчанию',
        asc: 'По названию (A-Z, А-Я)',
        desc: 'По названию (Z-A, Я-А)',
        'date-desc': 'Сначала новые',
        'date-asc': 'Сначала старые',
    },
} as const;

/** Подписи активной сортировки, показываемые на кнопке фильтра. */
export const PROJECTS_SORT_BADGE_LABELS: Record<ProjectSortOrder, string> = {
    none: '',
    asc: 'A-Z, А-Я',
    desc: 'Z-A, Я-А',
    'date-desc': 'Сначала новые',
    'date-asc': 'Сначала старые',
};
