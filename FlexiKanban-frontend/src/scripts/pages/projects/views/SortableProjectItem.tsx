/**
 * @module ViewsSortableprojectitem
 * @description Обертка над карточкой проекта, подключающая dnd-kit sortable-поведение.
 */

import { memo } from 'react';
import { useSortable } from '@dnd-kit/sortable';
import { CSS } from '@dnd-kit/utilities';
import { Grid } from '@mui/material';

import type { Project } from '../types/project';
import { ProjectCard } from './ProjectCard';

import styles from './sortable-project-item.module.scss';

/** Свойства sortable-элемента проекта. */
interface SortableProjectItemProps {
    /** Проект, который нужно отрисовать. */
    project: Project;
    /** Обработчик открытия проекта. */
    onOpen: (projectId: string) => void;
    /** Обработчик удаления проекта. */
    onDelete: (id: string) => void;
    /** Обработчик приглашения участника. */
    onInvite: (id: string) => void;
    /** Обработчик открытия информации о проекте. */
    onInfo: (project: Project) => void;
    /** Необязательный обработчик редактирования проекта. */
    onEdit?: (project: Project) => void;
}

/**
 * Отрисовывает sortable-элемент проекта.
 * @param props - Свойства sortable-элемента
 * @returns JSX-разметка элемента в сетке проектов
 */
export const SortableProjectItem = memo(({
    project,
    onOpen,
    onDelete,
    onInvite,
    onInfo,
    onEdit,
}: SortableProjectItemProps) => {
    const {
        attributes,
        listeners,
        setNodeRef,
        transform,
        transition,
        isDragging,
    } = useSortable({ id: project.id });

    const style = {
        transform: CSS.Transform.toString(transform),
        transition,
    };

    return (
        <Grid
            item
            xs={12}
            sm={12}
            md={6}
            ref={setNodeRef}
            style={style}
            {...attributes}
            className={`${styles.gridItem} ${isDragging ? styles.dragging : ''}`}
        >
            <ProjectCard
                project={project}
                onOpen={onOpen}
                onDelete={onDelete}
                onInvite={onInvite}
                onInfo={onInfo}
                onEdit={onEdit}
                dragHandleListeners={listeners}
                isDragging={isDragging}
            />
        </Grid>
    );
});

SortableProjectItem.displayName = 'SortableProjectItem';
