/**
 * @module ProjectPageSortMenu
 * @description Локальный блок меню сортировки страницы проекта.
 */

import { Fade, Menu, MenuItem } from '@mui/material';

import { HEADER_SAFE_DROPDOWN_Z_INDEX } from '../../../components/SearchSuggestionsField';
import { PROJECT_PAGE_TEXT } from '../constants/project.constants';
import type { ProjectPageSortOrder } from '../types/projectPage';

import styles from './project-page-sort-menu.module.scss';

/** Свойства меню сортировки страницы проекта. */
interface ProjectPageSortMenuProps {
    /** Элемент-якорь для позиционирования меню. */
    anchorElement: HTMLElement | null;
    /** Активный режим сортировки. */
    sortOrder: ProjectPageSortOrder;
    /** Обработчик закрытия меню. */
    onClose: () => void;
    /** Обработчик выбора нового режима сортировки. */
    onSelect: (order: ProjectPageSortOrder) => void;
}

/**
 * Отрисовывает меню сортировки страницы проекта.
 * @param props - Свойства меню сортировки страницы проекта
 * @returns JSX-разметка меню сортировки
 */
export const ProjectPageSortMenu = ({
    anchorElement,
    sortOrder,
    onClose,
    onSelect,
}: ProjectPageSortMenuProps) => {
    return (
        <Menu
            anchorEl={anchorElement}
            open={Boolean(anchorElement)}
            onClose={onClose}
            disableScrollLock
            TransitionComponent={Fade}
            transitionDuration={300}
            anchorOrigin={{
                vertical: 'bottom',
                horizontal: 'right',
            }}
            transformOrigin={{
                vertical: 'top',
                horizontal: 'right',
            }}
            slotProps={{
                root: {
                    className: styles.menuRoot,
                    style: {
                        zIndex: HEADER_SAFE_DROPDOWN_Z_INDEX,
                    },
                },
                paper: {
                    className: styles.menuPaper,
                },
                list: {
                    className: styles.menuList,
                },
            }}
        >
            <MenuItem onClick={() => onSelect('none')} selected={sortOrder === 'none'} className={styles.menuItem}>
                {PROJECT_PAGE_TEXT.sortMenu.none}
            </MenuItem>
            <MenuItem onClick={() => onSelect('asc')} selected={sortOrder === 'asc'} className={styles.menuItem}>
                {PROJECT_PAGE_TEXT.sortMenu.asc}
            </MenuItem>
            <MenuItem onClick={() => onSelect('desc')} selected={sortOrder === 'desc'} className={styles.menuItem}>
                {PROJECT_PAGE_TEXT.sortMenu.desc}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('position-asc')}
                selected={sortOrder === 'position-asc'}
                className={styles.menuItem}
            >
                {PROJECT_PAGE_TEXT.sortMenu['position-asc']}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('position-desc')}
                selected={sortOrder === 'position-desc'}
                className={styles.menuItem}
            >
                {PROJECT_PAGE_TEXT.sortMenu['position-desc']}
            </MenuItem>
        </Menu>
    );
};
