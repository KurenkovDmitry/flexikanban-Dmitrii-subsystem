/**
 * @module ProjectsSection
 * @description Локальный блок секции проектов с заголовком, счетчиком и анимируемым контейнером.
 */

import type { ReactNode } from 'react';
import { Typography } from '@mui/material';

import styles from './projects-section.module.scss';

/** Вариант оформления секции проектов. */
type ProjectsSectionVariant = 'favorites' | 'all';

/** Состояние анимации контейнера секции. */
type ProjectsSectionAnimation = 'pending' | 'animate' | 'animate-delayed';

/** Свойства локального блока секции проектов. */
interface ProjectsSectionProps {
    /** Заголовок секции. */
    title: string;
    /** Количество элементов в секции. */
    count: number;
    /** Оформление секции. */
    variant: ProjectsSectionVariant;
    /** Состояние анимации контейнера. */
    animationState: ProjectsSectionAnimation;
    /** Необязательный ведущий элемент рядом с заголовком. */
    leading?: ReactNode;
    /** Содержимое секции. */
    children: ReactNode;
}

/** Карта модификаторов оформления секции. */
const SECTION_VARIANT_CLASSNAME: Record<ProjectsSectionVariant, string> = {
    favorites: styles.favorites,
    all: styles.all,
};

/** Карта модификаторов заголовка секции. */
const SECTION_HEADER_CLASSNAME: Record<ProjectsSectionVariant, string> = {
    favorites: styles.headerFavorites,
    all: styles.headerAll,
};

/** Карта модификаторов заголовка текста. */
const SECTION_TITLE_CLASSNAME: Record<ProjectsSectionVariant, string> = {
    favorites: styles.titleFavorites,
    all: styles.titleAll,
};

/** Карта модификаторов счетчика. */
const SECTION_COUNTER_CLASSNAME: Record<ProjectsSectionVariant, string> = {
    favorites: styles.counterFavorites,
    all: styles.counterAll,
};

/** Карта модификаторов состояния анимации. */
const SECTION_ANIMATION_CLASSNAME: Record<ProjectsSectionAnimation, string> = {
    pending: styles.containerPending,
    animate: styles.containerAnimate,
    'animate-delayed': styles.containerAnimateDelayed,
};

/**
 * Отрисовывает секцию проектов с единым оформлением.
 * @param props - Свойства секции проектов
 * @returns JSX-разметка секции проектов
 */
export const ProjectsSection = ({
    title,
    count,
    variant,
    animationState,
    leading,
    children,
}: ProjectsSectionProps) => {
    return (
        <div className={styles.section}>
            <div
                className={[
                    styles.container,
                    SECTION_VARIANT_CLASSNAME[variant],
                    SECTION_ANIMATION_CLASSNAME[animationState],
                ].join(' ')}
            >
                <div className={`${styles.header} ${SECTION_HEADER_CLASSNAME[variant]}`}>
                    <div className={styles.titleWrapper}>
                        {leading ?? (variant === 'favorites' ? (
                            <span className={`material-icons ${styles.favoritesIcon}`}>star</span>
                        ) : null)}
                        <Typography
                            variant="h6"
                            className={`${styles.title} ${SECTION_TITLE_CLASSNAME[variant]}`}
                        >
                            {title}
                        </Typography>
                    </div>

                    <div className={`${styles.counter} ${SECTION_COUNTER_CLASSNAME[variant]}`}>
                        {count}
                    </div>
                </div>

                <div className={styles.content}>
                    {children}
                </div>
            </div>
        </div>
    );
};
