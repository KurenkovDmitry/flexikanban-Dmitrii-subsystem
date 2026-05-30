/**
 * @module ProjectPageLoadingShell
 * @description Локальный skeleton-экран для страницы проекта.
 */

import { Grid, Skeleton } from '@mui/material';

import styles from './project-page-loading-shell.module.scss';

/**
 * Отрисовывает экран загрузки страницы проекта.
 * @returns JSX-разметка скелетона страницы проекта
 */
export const ProjectPageLoadingShell = () => (
    <div className={styles.page}>
        <div className={styles.header}>
            <div className={styles.titleTile}>
                <Skeleton variant="circular" width={44} height={44} />
                <Skeleton variant="text" width={280} height={44} />
            </div>

            <div className={styles.controls}>
                <Skeleton variant="rounded" height={54} className={styles.growSkeleton} />
                <Skeleton variant="rounded" width={86} height={54} className={styles.buttonSkeleton} />
            </div>
        </div>

        <div className={styles.content}>
            <section className={styles.boardsSection}>
                <div className={styles.sectionContainer}>
                    <div className={styles.sectionHeader}>
                        <div className={styles.titleWrapper}>
                            <Skeleton variant="circular" width={28} height={28} />
                            <Skeleton variant="text" width={180} height={30} />
                        </div>

                        <div className={styles.sectionActions}>
                            <Skeleton variant="rounded" width={150} height={42} className={styles.innerSkeleton} />
                            <Skeleton variant="rounded" width={48} height={32} className={styles.counterSkeleton} />
                        </div>
                    </div>

                    <div className={styles.sectionContent}>
                        <Grid container spacing={3}>
                            {Array.from({ length: 3 }).map((_, index) => (
                                <Grid item xs={12} sm={6} md={4} key={index}>
                                    <Skeleton variant="rounded" height={236} className={styles.cardSkeleton} />
                                </Grid>
                            ))}
                        </Grid>
                    </div>
                </div>
            </section>

            <div className={styles.filesSection}>
                <Skeleton variant="rounded" height={248} className={styles.filesSkeleton} />
            </div>
        </div>
    </div>
);
