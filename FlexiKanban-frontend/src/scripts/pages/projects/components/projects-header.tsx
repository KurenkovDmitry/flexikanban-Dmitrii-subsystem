/**
 * @module ProjectsHeader
 * @description Локальный блок заголовка страницы проектов с поиском и сортировкой.
 */

import { AnimatePresence, motion } from 'framer-motion';
import FilterListIcon from '@mui/icons-material/FilterList';
import { ButtonBase, Typography } from '@mui/material';

import {
    SearchSuggestionsField,
} from '../../../components/SearchSuggestionsField';
import { PROJECTS_PAGE_TEXT, PROJECTS_SORT_BADGE_LABELS } from '../constants/projects.constants';
import type { ProjectSortOrder } from '../types/project';

import styles from './projects-header.module.scss';

/** Свойства заголовка страницы проектов. */
interface ProjectsHeaderProps {
    /** Доступные варианты заголовков проектов для search suggestions. */
    projectTitles: string[];
    /** Текущее значение строки поиска. */
    searchQuery: string;
    /** Активный режим сортировки. */
    sortOrder: ProjectSortOrder;
    /** Завершилась ли анимация входа страницы. */
    isTransitionComplete: boolean;
    /** Обработчик изменения строки поиска. */
    onSearchQueryChange: (value: string) => void;
    /** Обработчик открытия меню сортировки. */
    onSortButtonClick: (anchorElement: HTMLElement) => void;
}

/**
 * Отрисовывает заголовок страницы проектов.
 * @param props - Свойства заголовка страницы проектов
 * @returns JSX-разметка заголовка страницы проектов
 */
export const ProjectsHeader = ({
    projectTitles,
    searchQuery,
    sortOrder,
    isTransitionComplete,
    onSearchQueryChange,
    onSortButtonClick,
}: ProjectsHeaderProps) => {
    return (
        <div className={styles.header}>
            <Typography
                variant="h4"
                component="h1"
                className={`${styles.title} ${isTransitionComplete ? styles.titleAnimate : styles.titlePending}`}
            >
                {PROJECTS_PAGE_TEXT.title}
            </Typography>

            <div className={styles.controls}>
                <SearchSuggestionsField
                    options={projectTitles}
                    className={styles.searchInput}
                    value={searchQuery}
                    placeholder={PROJECTS_PAGE_TEXT.searchPlaceholder}
                    onChange={onSearchQueryChange}
                />

                <ButtonBase
                    component={motion.div}
                    layout
                    onClick={(event) => onSortButtonClick(event.currentTarget as HTMLElement)}
                    className={`${styles.sortButton} ${sortOrder !== 'none' ? styles.sortButtonActive : ''}`}
                    aria-label={PROJECTS_PAGE_TEXT.sortButtonLabel}
                >
                    <FilterListIcon />
                    <AnimatePresence mode="wait">
                        {sortOrder !== 'none' && (
                            <motion.span
                                key={sortOrder}
                                initial={{ width: 0, opacity: 0, marginLeft: 0 }}
                                animate={{ width: 'auto', opacity: 1, marginLeft: 8 }}
                                exit={{ width: 0, opacity: 0, marginLeft: 0 }}
                                className={styles.sortLabel}
                            >
                                {PROJECTS_SORT_BADGE_LABELS[sortOrder]}
                            </motion.span>
                        )}
                    </AnimatePresence>
                </ButtonBase>
            </div>
        </div>
    );
};
