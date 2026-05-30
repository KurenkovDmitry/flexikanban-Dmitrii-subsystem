/**
 * @module ViewsBoardcard
 * @description Компонент карточки доски на странице проекта.
 */

import { memo } from 'react';
import { DraggableSyntheticListeners } from '@dnd-kit/core';
import { Card, CardActions, CardContent, IconButton, Tooltip, Typography } from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import DragIndicatorIcon from '@mui/icons-material/DragIndicator';
import EditIcon from '@mui/icons-material/Edit';

import { Board } from '../../../types/board';
import { BoardPreviewData } from '../types/projectPage';

import { BoardPreview, BoardPreviewPlaceholder } from './BoardPreview';

import styles from './board-card.module.scss';

/** Свойства карточки доски. */
interface BoardCardProps {
    /** Данные доски. */
    board: Board;
    /** Обработчик удаления доски. */
    onDelete: (id: string) => void;
    /** Обработчик редактирования доски. */
    onEdit: (board: Board) => void;
    /** Слушатели drag handle для dnd-kit. */
    dragHandleListeners?: DraggableSyntheticListeners;
    /** Признак активного перетаскивания карточки. */
    isDragging?: boolean;
    /** Обработчик открытия доски. */
    onClick?: () => void;
    /** Данные миниатюры доски. */
    previewData?: BoardPreviewData;
}

/**
 * Отрисовывает карточку доски.
 * @param props - Свойства карточки доски
 * @returns JSX-разметка карточки доски
 */
export const BoardCard = memo(({
    board,
    onDelete,
    onEdit,
    dragHandleListeners,
    isDragging = false,
    onClick,
    previewData,
}: BoardCardProps) => {
    return (
        <Card
            onClick={onClick}
            className={`${styles.card} ${isDragging ? styles.cardDragging : ''}`}
        >
            <CardContent className={styles.content}>
                <div className={styles.headerRow}>
                    <div className={styles.boardIconShell} aria-hidden="true">
                        <span className={`material-icons ${styles.boardIcon}`}>dashboard</span>
                    </div>

                    <div className={styles.titleWrapper}>
                        <Tooltip title={board.title}>
                            <Typography variant="h6" component="div" noWrap className={styles.title}>
                                {board.title}
                            </Typography>
                        </Tooltip>
                    </div>
                </div>

                {dragHandleListeners && (
                    <IconButton
                        size="small"
                        {...dragHandleListeners}
                        className={styles.dragHandle}
                        onClick={(event) => event.stopPropagation()}
                    >
                        <DragIndicatorIcon fontSize="small" />
                    </IconButton>
                )}

                <Typography variant="body2" className={styles.description}>
                    {board.comment || 'Нет описания'}
                </Typography>

                {previewData ? (
                    <BoardPreview data={previewData} />
                ) : (
                    <BoardPreviewPlaceholder />
                )}
            </CardContent>

            <CardActions disableSpacing className={styles.actions}>
                <Tooltip title="Редактировать" disableInteractive>
                    <IconButton
                        size="small"
                        className={styles.actionButton}
                        onClick={(event) => {
                            event.stopPropagation();
                            onEdit(board);
                        }}
                    >
                        <EditIcon className={styles.actionIcon} />
                    </IconButton>
                </Tooltip>
                <Tooltip title="Удалить" disableInteractive>
                    <IconButton
                        size="small"
                        color="error"
                        className={styles.deleteButton}
                        onClick={(event) => {
                            event.stopPropagation();
                            onDelete(board.id);
                        }}
                    >
                        <DeleteIcon className={styles.actionIcon} />
                    </IconButton>
                </Tooltip>
            </CardActions>
        </Card>
    );
});

BoardCard.displayName = 'BoardCard';
