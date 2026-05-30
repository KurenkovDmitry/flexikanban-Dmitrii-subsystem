/**
 * @module ProjectsSortMenu
 * @description Локальный блок меню сортировки страницы проектов.
 */

import { Fade, Menu, MenuItem } from '@mui/material';

import { HEADER_SAFE_DROPDOWN_Z_INDEX } from '../../../components/SearchSuggestionsField';
import { PROJECTS_PAGE_TEXT } from '../constants/projects.constants';
import type { ProjectSortOrder } from '../types/project';

import styles from './projects-sort-menu.module.scss';

/** Свойства меню сортировки проектов. */
interface ProjectsSortMenuProps {
    /** Элемент-якорь для открытия меню. */
    anchorElement: HTMLElement | null;
    /** Активный режим сортировки. */
    sortOrder: ProjectSortOrder;
    /** Обработчик закрытия меню. */
    onClose: () => void;
    /** Обработчик выбора режима сортировки. */
    onSelect: (order: ProjectSortOrder) => void;
}

/**
 * Отрисовывает меню сортировки страницы проектов.
 * @param props - Свойства меню сортировки
 * @returns JSX-разметка меню сортировки
 */
export const ProjectsSortMenu = ({
    anchorElement,
    sortOrder,
    onClose,
    onSelect,
}: ProjectsSortMenuProps) => {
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
            <MenuItem
                onClick={() => onSelect('none')}
                selected={sortOrder === 'none'}
                className={styles.menuItem}
            >
                {PROJECTS_PAGE_TEXT.sortMenu.none}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('asc')}
                selected={sortOrder === 'asc'}
                className={styles.menuItem}
            >
                {PROJECTS_PAGE_TEXT.sortMenu.asc}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('desc')}
                selected={sortOrder === 'desc'}
                className={styles.menuItem}
            >
                {PROJECTS_PAGE_TEXT.sortMenu.desc}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('date-desc')}
                selected={sortOrder === 'date-desc'}
                className={styles.menuItem}
            >
                {PROJECTS_PAGE_TEXT.sortMenu['date-desc']}
            </MenuItem>
            <MenuItem
                onClick={() => onSelect('date-asc')}
                selected={sortOrder === 'date-asc'}
                className={styles.menuItem}
            >
                {PROJECTS_PAGE_TEXT.sortMenu['date-asc']}
            </MenuItem>
        </Menu>
    );
};
