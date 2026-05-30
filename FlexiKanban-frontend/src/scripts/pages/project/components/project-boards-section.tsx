/**
 * @module ProjectBoardsSection
 * @description Локальная секция списка досок страницы проекта.
 */

import { useCallback, useMemo, useState } from 'react';
import {
    DragOverlay,
    DndContext,
    closestCenter,
    type DragEndEvent,
    type DragStartEvent,
    type SensorDescriptor,
    type SensorOptions,
} from '@dnd-kit/core';
import { SortableContext, rectSortingStrategy } from '@dnd-kit/sortable';
import AddIcon from '@mui/icons-material/Add';
import { Grid, Typography } from '@mui/material';

import { PROJECT_PAGE_TEXT } from '../constants/project.constants';
import type { Board, BoardPreviewData } from '../types/projectPage';

import { BoardCard } from '../views/BoardCard';
import { SortableBoardItem } from '../views/SortableBoardItem';

import styles from './project-boards-section.module.scss';

/** Свойства секции досок проекта. */
interface ProjectBoardsSectionProps {
    /** Список досок проекта. */
    boards: Board[];
    /** Функция получения preview-данных доски. */
    getBoardPreview: (boardId: string) => BoardPreviewData | undefined;
    /** Сенсоры dnd-kit. */
    sensors: SensorDescriptor<SensorOptions>[];
    /** Завершилась ли анимация входа страницы. */
    isTransitionComplete: boolean;
    /** Обработчик завершения перетаскивания. */
    onReorderBoards: (event: DragEndEvent) => Promise<void> | void;
    /** Обработчик открытия модалки создания доски. */
    onOpenCreateModal: () => void;
    /** Обработчик запроса на удаление доски. */
    onRequestDeleteBoard: (board: Board) => void;
    /** Обработчик запроса на редактирование доски. */
    onRequestEditBoard: (board: Board) => void;
    /** Обработчик открытия доски. */
    onOpenBoard: (boardId: string) => void;
}

/**
 * Отрисовывает секцию досок страницы проекта.
 * @param props - Свойства секции досок
 * @returns JSX-разметка секции досок
 */
export const ProjectBoardsSection = ({
    boards,
    getBoardPreview,
    sensors,
    isTransitionComplete,
    onReorderBoards,
    onOpenCreateModal,
    onRequestDeleteBoard,
    onRequestEditBoard,
    onOpenBoard,
}: ProjectBoardsSectionProps) => {
    const [activeId, setActiveId] = useState<string | null>(null);

    const activeBoard = useMemo(
        () => (activeId ? boards.find((board) => board.id === activeId) ?? null : null),
        [activeId, boards],
    );

    const handleDragStart = useCallback((event: DragStartEvent) => {
        setActiveId(event.active.id as string);
    }, []);

    const handleDragCancel = useCallback(() => {
        setActiveId(null);
    }, []);

    const handleDragEnd = useCallback(async (event: DragEndEvent) => {
        setActiveId(null);
        await onReorderBoards(event);
    }, [onReorderBoards]);

    return (
        <DndContext
            sensors={sensors}
            collisionDetection={closestCenter}
            onDragStart={handleDragStart}
            onDragEnd={(event) => {
                void handleDragEnd(event);
            }}
            onDragCancel={handleDragCancel}
        >
            <section className={styles.section}>
                <div
                    className={`${styles.container} ${isTransitionComplete ? styles.containerAnimate : styles.containerPending}`}
                >
                    <div className={styles.header}>
                        <div className={styles.titleWrapper}>
                            <span className={`material-icons ${styles.sectionIcon}`}>dashboard</span>
                            <Typography variant="h6" className={styles.title}>
                                {PROJECT_PAGE_TEXT.boardsTitle}
                            </Typography>
                        </div>

                        <div className={styles.actions}>
                            <button
                                className={styles.addButton}
                                onClick={onOpenCreateModal}
                                type="button"
                            >
                                <AddIcon className={styles.addButtonIcon} />
                                {PROJECT_PAGE_TEXT.createBoardButton}
                            </button>

                            <div className={styles.counter}>
                                {boards.length}
                            </div>
                        </div>
                    </div>

                    <div className={styles.content}>
                        <SortableContext
                            items={boards.map((board) => board.id)}
                            strategy={rectSortingStrategy}
                        >
                            <Grid container spacing={3}>
                                {boards.map((board) => (
                                    <SortableBoardItem
                                        key={board.id}
                                        board={board}
                                        onDelete={onRequestDeleteBoard}
                                        onEdit={onRequestEditBoard}
                                        onOpen={onOpenBoard}
                                        previewData={getBoardPreview(board.id)}
                                    />
                                ))}

                                {boards.length === 0 && (
                                    <Grid item xs={12}>
                                        <div className={styles.emptyState}>
                                            <div className={styles.emptyIconWrapper}>
                                                <span className={`material-icons ${styles.emptyIcon}`}>
                                                    dashboard_customize
                                                </span>
                                            </div>
                                            <Typography variant="h6" className={styles.emptyTitle}>
                                                {PROJECT_PAGE_TEXT.emptyBoardsTitle}
                                            </Typography>
                                            <Typography variant="body2" className={styles.emptyDescription}>
                                                {PROJECT_PAGE_TEXT.emptyBoardsDescription}
                                            </Typography>
                                        </div>
                                    </Grid>
                                )}
                            </Grid>
                        </SortableContext>
                    </div>
                </div>
            </section>

            <DragOverlay>
                {activeBoard ? (
                    <div className={styles.overlayCard}>
                        <BoardCard
                            board={activeBoard}
                            onDelete={() => undefined}
                            onEdit={() => undefined}
                            isDragging
                            previewData={getBoardPreview(activeBoard.id)}
                        />
                    </div>
                ) : null}
            </DragOverlay>
        </DndContext>
    );
};
