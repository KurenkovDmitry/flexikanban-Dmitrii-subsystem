/**
 * @module ProjectPageHeader
 * @description Локальный блок заголовка страницы проекта с поиском и сортировкой.
 */

import { AnimatePresence, motion } from 'framer-motion';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import FilterListIcon from '@mui/icons-material/FilterList';
import { ButtonBase, IconButton, Typography } from '@mui/material';

import { SearchSuggestionsField } from '../../../components/SearchSuggestionsField';
import { PROJECT_PAGE_SORT_BADGE_LABELS, PROJECT_PAGE_TEXT } from '../constants/project.constants';
import type { ProjectPageSortOrder } from '../types/projectPage';

import styles from './project-page-header.module.scss';

/** Свойства заголовка страницы проекта. */
interface ProjectPageHeaderProps {
    /** Текст главного заголовка страницы. */
    title: string;
    /** Доступные варианты названий досок для поиска. */
    boardTitleOptions: string[];
    /** Текущее значение поисковой строки. */
    searchQuery: string;
    /** Активный режим сортировки. */
    sortOrder: ProjectPageSortOrder;
    /** Завершилась ли анимация входа страницы. */
    isTransitionComplete: boolean;
    /** Обработчик возврата к предыдущему экрану. */
    onGoBack: () => void;
    /** Обработчик изменения поисковой строки. */
    onSearchQueryChange: (value: string) => void;
    /** Обработчик открытия меню сортировки. */
    onSortButtonClick: (anchorElement: HTMLElement) => void;
}

/**
 * Отрисовывает заголовок страницы проекта.
 * @param props - Свойства заголовка страницы проекта
 * @returns JSX-разметка заголовка страницы проекта
 */
export const ProjectPageHeader = ({
    title,
    boardTitleOptions,
    searchQuery,
    sortOrder,
    isTransitionComplete,
    onGoBack,
    onSearchQueryChange,
    onSortButtonClick,
}: ProjectPageHeaderProps) => {
    return (
        <div className={styles.header}>
            <div className={styles.titleTile}>
                <IconButton
                    onClick={onGoBack}
                    className={styles.backButton}
                    aria-label="Назад к списку проектов"
                >
                    <ArrowBackIcon className={styles.backIcon} />
                </IconButton>

                <div className={styles.titleWrapper}>
                    <Typography
                        variant="h5"
                        component="h1"
                        className={`${styles.title} ${isTransitionComplete ? styles.titleAnimate : styles.titlePending}`}
                    >
                        {title}
                    </Typography>
                </div>
            </div>

            <div className={styles.controls}>
                <SearchSuggestionsField
                    options={boardTitleOptions}
                    className={styles.searchInput}
                    value={searchQuery}
                    placeholder={PROJECT_PAGE_TEXT.searchPlaceholder}
                    onChange={onSearchQueryChange}
                />

                <ButtonBase
                    component={motion.div}
                    layout
                    onClick={(event) => onSortButtonClick(event.currentTarget as HTMLElement)}
                    className={`${styles.sortButton} ${sortOrder !== 'none' ? styles.sortButtonActive : ''}`}
                    aria-label={PROJECT_PAGE_TEXT.sortButtonLabel}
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
                                {PROJECT_PAGE_SORT_BADGE_LABELS[sortOrder]}
                            </motion.span>
                        )}
                    </AnimatePresence>
                </ButtonBase>
            </div>
        </div>
    );
};
