/**
 * @module ProjectsFloatingFab
 * @description Локальная плавающая кнопка создания проекта для страницы проектов.
 */

import { createPortal } from 'react-dom';
import { motion } from 'framer-motion';
import { IconButton } from '@mui/material';

import { PROJECTS_PAGE_TEXT } from '../constants/projects.constants';

import styles from './projects-floating-fab.module.scss';

/** Свойства плавающей кнопки создания проекта. */
interface ProjectsFloatingFabProps {
    /** Нужно ли рендерить кнопку поверх страницы. */
    visible: boolean;
    /** Обработчик открытия модалки создания проекта. */
    onClick: () => void;
}

/**
 * Отрисовывает плавающую кнопку создания проекта через portal.
 * @param props - Свойства плавающей кнопки
 * @returns JSX-разметка плавающей кнопки или `null`
 */
export const ProjectsFloatingFab = ({
    visible,
    onClick,
}: ProjectsFloatingFabProps) => {
    if (!visible) {
        return null;
    }

    return createPortal(
        <div className={styles.container}>
            <motion.div
                className={styles.motion}
                initial={{ scale: 1 }}
                animate={{ scale: [1, 1.14, 1] }}
                transition={{
                    duration: 0.45,
                    times: [0, 0.45, 1],
                    ease: 'easeInOut',
                }}
                whileHover={{ scale: 1.08 }}
                whileTap={{ scale: 0.95 }}
            >
                <IconButton
                    onClick={onClick}
                    className={styles.fab}
                    aria-label={PROJECTS_PAGE_TEXT.floatingCreateLabel}
                >
                    <span className={`material-icons ${styles.icon}`}>add</span>
                </IconButton>
            </motion.div>
        </div>,
        document.body
    );
};
