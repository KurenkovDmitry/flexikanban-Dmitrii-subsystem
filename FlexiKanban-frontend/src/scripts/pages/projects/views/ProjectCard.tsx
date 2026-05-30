/**
 * @module ViewsProjectcard
 * @description Карточка проекта с действиями, drag-handle и пометкой подпроекта.
 */

import React from 'react';
import type { DraggableSyntheticListeners } from '@dnd-kit/core';
import { AnimatePresence, motion } from 'framer-motion';
import {
    Card,
    CardActions,
    CardContent,
    Chip,
    IconButton,
    Tooltip,
    Typography,
    useMediaQuery,
} from '@mui/material';
import AccountTreeIcon from '@mui/icons-material/AccountTree';
import DeleteIcon from '@mui/icons-material/Delete';
import DragIndicatorIcon from '@mui/icons-material/DragIndicator';
import InfoIcon from '@mui/icons-material/Info';
import PersonAddIcon from '@mui/icons-material/PersonAdd';

import { SecureImage } from '../../../components/SecureImage';
import type { Project } from '../types/project';

import styles from './project-card.module.scss';

/** Свойства карточки проекта. */
interface ProjectCardProps {
    /** Проект, который нужно отрисовать. */
    project: Project;
    /** Обработчик открытия проекта. */
    onOpen: (projectId: string) => void;
    /** Обработчик удаления проекта. */
    onDelete: (id: string) => void;
    /** Обработчик приглашения участника. */
    onInvite: (id: string) => void;
    /** Обработчик открытия модалки с информацией. */
    onInfo: (project: Project) => void;
    /** Необязательный обработчик редактирования. */
    onEdit?: (project: Project) => void;
    /** Слушатели drag-handle от dnd-kit. */
    dragHandleListeners?: DraggableSyntheticListeners;
    /** Признак активного перетаскивания карточки. */
    isDragging?: boolean;
}

/** Запасной аватар проекта при отсутствии пользовательской иконки. */
const DEFAULT_PROJECT_ICON = 'https://cdn-icons-png.flaticon.com/512/1087/1087927.png';

/**
 * Отрисовывает карточку проекта.
 * @param props - Свойства карточки проекта
 * @returns JSX-разметка карточки проекта
 */
export const ProjectCard: React.FC<ProjectCardProps> = React.memo(({
    project,
    onOpen,
    onDelete,
    onInvite,
    onInfo,
    onEdit,
    dragHandleListeners,
    isDragging,
}) => {
    const isMobile = useMediaQuery('(max-width:599.95px)');
    const subProjectContext = project.subproject_context;
    const isSubProject = Boolean(subProjectContext || project.parent_id);
    const subProjectPath = subProjectContext
        ? `${subProjectContext.parent_project_title} / ${subProjectContext.parent_board_title} / ${subProjectContext.parent_task_title}`
        : '';

    /**
     * Открывает страницу проекта, если карточка не участвует в drag-and-drop.
     */
    const handleCardClick = () => {
        if (!isDragging) {
            onOpen(project.id);
        }
    };

    return (
        <Card
            onClick={handleCardClick}
            className={`${styles.card} ${isDragging ? styles.cardDragging : ''}`}
        >
            <CardContent className={styles.cardContent}>
                <div className={styles.headerRow}>
                    <AnimatePresence>
                        {project.favorite && (
                            <span>
                                <motion.span
                                    className={`material-icons ${styles.favoriteIcon}`}
                                    initial={{ scale: 0, rotate: -180 }}
                                    animate={{ scale: 1, rotate: 0 }}
                                    exit={{ scale: 0, rotate: 180 }}
                                    transition={{ type: 'spring', stiffness: 260, damping: 20 }}
                                >
                                    star
                                </motion.span>
                            </span>
                        )}
                    </AnimatePresence>

                    <SecureImage
                        src={project.avatar_url || ''}
                        fallback={DEFAULT_PROJECT_ICON}
                        alt=""
                        className={styles.projectAvatar}
                    />

                    <div className={styles.titleWrapper}>
                        <div className={styles.titleRow}>
                            <Tooltip title={project.title}>
                                <Typography
                                    variant="subtitle1"
                                    component="div"
                                    noWrap
                                    className={styles.titleText}
                                >
                                    {project.title}
                                </Typography>
                            </Tooltip>
                        </div>

                        <Typography variant="caption" className={styles.dateText}>
                            {project.created_at
                                ? new Date(project.created_at).toLocaleDateString('ru-RU')
                                : 'Дата не указана'}
                        </Typography>
                    </div>
                </div>

                <IconButton
                    size="small"
                    {...dragHandleListeners}
                    onClick={(event) => event.stopPropagation()}
                    className={styles.dragHandle}
                    aria-label="Перетащить проект"
                >
                    <DragIndicatorIcon fontSize="small" color="inherit" />
                </IconButton>

                <div className={styles.body}>
                    {isSubProject && (
                        <div className={styles.subProjectBlock}>
                            {isMobile ? (
                                <div className={styles.subProjectMobile}>
                                    <AccountTreeIcon className={styles.subProjectMobileIcon} />
                                    <Typography variant="caption" className={styles.subProjectMobileText}>
                                        {subProjectPath ? `Подпроект: ${subProjectPath}` : 'Подпроект задачи'}
                                    </Typography>
                                </div>
                            ) : (
                                <Tooltip
                                    arrow
                                    title={subProjectContext ? (
                                        <div className={styles.tooltipContent}>
                                            <Typography variant="caption">
                                                Проект: {subProjectContext.parent_project_title}
                                            </Typography>
                                            <Typography variant="caption">
                                                Доска: {subProjectContext.parent_board_title}
                                            </Typography>
                                            <Typography variant="caption">
                                                Задача: {subProjectContext.parent_task_title}
                                            </Typography>
                                        </div>
                                    ) : 'Подпроект задачи'}
                                >
                                    <Chip
                                        icon={<AccountTreeIcon />}
                                        label={subProjectContext ? 'Подпроект задачи' : 'Подпроект'}
                                        size="small"
                                        className={styles.subProjectChip}
                                    />
                                </Tooltip>
                            )}
                        </div>
                    )}

                    <Typography variant="body2" className={styles.description}>
                        {project.comment || 'Нет описания'}
                    </Typography>
                </div>
            </CardContent>

            <CardActions disableSpacing className={styles.actions}>
                <Tooltip title="Редактировать" disableInteractive>
                    <IconButton
                        size="small"
                        onClick={(event) => {
                            event.stopPropagation();
                            onEdit?.(project);
                        }}
                        className={styles.actionButton}
                    >
                        <span className={`material-icons ${styles.materialActionIcon}`}>edit</span>
                    </IconButton>
                </Tooltip>

                <Tooltip title="Пригласить" disableInteractive>
                    <IconButton
                        size="small"
                        onClick={(event) => {
                            event.stopPropagation();
                            onInvite(project.id);
                        }}
                        className={styles.actionButton}
                    >
                        <PersonAddIcon className={styles.actionIcon} />
                    </IconButton>
                </Tooltip>

                <Tooltip title="Инфо" disableInteractive>
                    <IconButton
                        size="small"
                        onClick={(event) => {
                            event.stopPropagation();
                            onInfo(project);
                        }}
                        className={styles.actionButton}
                    >
                        <InfoIcon className={styles.actionIcon} />
                    </IconButton>
                </Tooltip>

                <Tooltip title="Удалить" disableInteractive>
                    <IconButton
                        size="small"
                        color="error"
                        onClick={(event) => {
                            event.stopPropagation();
                            onDelete(project.id);
                        }}
                        className={styles.deleteAction}
                    >
                        <DeleteIcon className={styles.actionIcon} />
                    </IconButton>
                </Tooltip>
            </CardActions>
        </Card>
    );
});

ProjectCard.displayName = 'ProjectCard';
