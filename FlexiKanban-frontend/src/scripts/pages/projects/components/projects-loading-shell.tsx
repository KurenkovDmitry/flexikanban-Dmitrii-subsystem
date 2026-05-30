/**
 * @module ProjectsLoadingShell
 * @description Скелетон-состояние страницы проектов до завершения загрузки данных.
 */

import { Container, Grid, Skeleton } from '@mui/material';

import pageStyles from '../views/projects.module.scss';

import headerStyles from './projects-header.module.scss';
import sectionStyles from './projects-section.module.scss';
import styles from './projects-loading-shell.module.scss';

/**
 * Отрисовывает скелетон-состояние страницы проектов.
 * @returns JSX-разметка состояния загрузки страницы проектов
 */
export const ProjectsLoadingShell = () => (
    <>
        <Container maxWidth="md" className={pageStyles.page}>
            <div className={headerStyles.header}>
                <Skeleton variant="text" width={240} height={56} className={styles.titleSkeleton} />

                <div className={headerStyles.controls}>
                    <Skeleton variant="rounded" className={styles.searchSkeleton} />
                    <Skeleton variant="rounded" className={styles.sortSkeleton} />
                </div>
            </div>
        </Container>

        <Container maxWidth="md">
            <div className={sectionStyles.section}>
                <div className={`${sectionStyles.container} ${sectionStyles.favorites}`}>
                    <div className={`${sectionStyles.header} ${sectionStyles.headerFavorites}`}>
                        <div className={sectionStyles.titleWrapper}>
                            <Skeleton variant="circular" width={28} height={28} />
                            <Skeleton variant="text" width={190} height={30} />
                        </div>

                        <Skeleton variant="rounded" className={styles.counterSkeleton} />
                    </div>

                    <div className={sectionStyles.content}>
                        <Grid container spacing={3}>
                            {Array.from({ length: 3 }).map((_, index) => (
                                <Grid item xs={12} sm={6} md={4} key={`favorite-loading-${index}`}>
                                    <Skeleton variant="rounded" className={styles.cardSkeleton} />
                                </Grid>
                            ))}
                        </Grid>
                    </div>
                </div>
            </div>

            <div className={sectionStyles.section}>
                <div className={`${sectionStyles.container} ${sectionStyles.all}`}>
                    <div className={`${sectionStyles.header} ${sectionStyles.headerAll}`}>
                        <div className={sectionStyles.titleWrapper}>
                            <Skeleton variant="circular" width={28} height={28} />
                            <Skeleton variant="text" width={210} height={30} />
                        </div>

                        <Skeleton variant="rounded" className={styles.counterSkeleton} />
                    </div>

                    <div className={sectionStyles.content}>
                        <Grid container spacing={3}>
                            {Array.from({ length: 6 }).map((_, index) => (
                                <Grid item xs={12} sm={6} md={4} key={`project-loading-${index}`}>
                                    <Skeleton variant="rounded" className={styles.cardSkeleton} />
                                </Grid>
                            ))}
                        </Grid>
                    </div>
                </div>
            </div>
        </Container>
    </>
);
