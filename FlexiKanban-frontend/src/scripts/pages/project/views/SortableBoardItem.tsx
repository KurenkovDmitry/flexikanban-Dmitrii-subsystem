/**
 * @module ViewsSortableboarditem
 * @description Обертка над карточкой доски с поддержкой сортировки через drag-and-drop.
 */

import { memo, useCallback, type CSSProperties } from 'react';
import { useSortable } from '@dnd-kit/sortable';
import { CSS } from '@dnd-kit/utilities';
import { Grid } from '@mui/material';

import { Board } from '../../../types/board';
import { BoardPreviewData } from '../types/projectPage';

import { BoardCard } from './BoardCard';

import styles from './sortable-board-item.module.scss';

/** Свойства сортируемого элемента доски. */
interface SortableBoardItemProps {
    /** Данные доски. */
    board: Board;
    /** Обработчик удаления доски. */
    onDelete: (board: Board) => void;
    /** Обработчик редактирования доски. */
    onEdit: (board: Board) => void;
    /** Обработчик открытия доски. */
    onOpen: (boardId: string) => void;
    /** Данные превью доски. */
    previewData?: BoardPreviewData;
}

/**
 * Отрисовывает один элемент сетки досок с поддержкой dnd-kit.
 * @param props - Свойства сортируемого элемента доски
 * @returns JSX-разметка элемента сетки досок
 */
export const SortableBoardItem = memo(({
    board,
    onDelete,
    onEdit,
    onOpen,
    previewData,
}: SortableBoardItemProps) => {
    const {
        attributes,
        listeners,
        setNodeRef,
        transform,
        transition,
        isDragging,
    } = useSortable({ id: board.id });

    const handleDelete = useCallback(() => onDelete(board), [onDelete, board]);
    const handleClick = useCallback(() => onOpen(board.id), [onOpen, board.id]);

    const style: CSSProperties = {
        transform: CSS.Transform.toString(transform),
        transition,
    };

    return (
        <Grid
            item
            xs={12}
            sm={6}
            md={4}
            ref={setNodeRef}
            style={style}
            className={`${styles.gridItem} ${isDragging ? styles.dragging : ''}`}
            {...attributes}
        >
            <BoardCard
                board={board}
                onDelete={handleDelete}
                onEdit={onEdit}
                dragHandleListeners={listeners}
                isDragging={isDragging}
                onClick={handleClick}
                previewData={previewData}
            />
        </Grid>
    );
});

SortableBoardItem.displayName = 'SortableBoardItem';
