/**
 * @module ViewsBoardpreview
 * @description Компонент preview-миниатюры доски для карточки проекта.
 */

import { useMemo, type CSSProperties } from 'react';

import { BoardPreviewData } from '../types/projectPage';

import styles from './board-preview.module.scss';

/** Свойства preview-миниатюры доски. */
interface BoardPreviewProps {
    /** Данные колонок и задач для миниатюры доски. */
    data: BoardPreviewData;
}

type PreviewCssVariables = CSSProperties & {
    '--board-preview-column-color'?: string;
    '--board-preview-task-color'?: string;
};

/**
 * Плейсхолдер превью доски.
 * Резервирует высоту карточки до прихода настоящих preview-данных, чтобы сетка не прыгала.
 * @returns JSX-разметка плейсхолдера миниатюры
 */
export const BoardPreviewPlaceholder = () => (
    <div className={`${styles.preview} ${styles.previewLoading}`} aria-hidden="true">
        <div className={styles.columns}>
            {Array.from({ length: 3 }).map((_, index) => (
                <div key={index} className={`${styles.column} ${styles.columnLoading}`}>
                    <div className={styles.columnHeaderSkeleton} />
                    <div className={styles.tasks}>
                        <div className={styles.taskSkeleton} />
                        <div className={styles.taskSkeleton} />
                        <div className={styles.taskSkeleton} />
                    </div>
                </div>
            ))}
        </div>
    </div>
);

/**
 * Отрисовывает миниатюру канбан-доски внутри карточки.
 * @param props - Свойства миниатюры доски
 * @returns JSX-разметка миниатюры доски
 */
export const BoardPreview = ({ data }: BoardPreviewProps) => {
    const tasksByColumn = useMemo(() => {
        return data.tasks.reduce<Record<string, typeof data.tasks>>((accumulator, task) => {
            if (!accumulator[task.column_id]) {
                accumulator[task.column_id] = [];
            }

            accumulator[task.column_id].push(task);
            return accumulator;
        }, {});
    }, [data]);

    if (data.columns.length === 0) {
        return (
            <div className={styles.preview}>
                <div className={styles.emptyState}>
                    <span className={`material-icons ${styles.emptyIcon}`}>dashboard_customize</span>
                    <span>Пустая доска</span>
                </div>
            </div>
        );
    }

    return (
        <div className={styles.preview}>
            <div className={styles.columns}>
                {data.columns.map((column) => {
                    const columnTasks = tasksByColumn[column.id] ?? [];
                    const columnStyle: PreviewCssVariables = {
                        '--board-preview-column-color': column.color || 'var(--accent-color)',
                    };

                    return (
                        <div key={column.id} className={styles.column}>
                            <div className={styles.columnHeader} style={columnStyle}>
                                <span className={styles.columnTitle}>
                                    {column.title}
                                </span>
                                <span className={styles.columnCount}>
                                    {columnTasks.length}
                                </span>
                            </div>

                            <div className={styles.tasks}>
                                {columnTasks.slice(0, 3).map((task) => {
                                    const taskStyle: PreviewCssVariables = {
                                        '--board-preview-task-color': task.color_indication,
                                    };

                                    return (
                                        <div key={task.id} className={styles.task}>
                                            {task.color_indication && (
                                                <div className={styles.taskStrip} style={taskStyle} />
                                            )}
                                            <span className={styles.taskTitle}>
                                                {task.title}
                                            </span>
                                        </div>
                                    );
                                })}

                                {columnTasks.length > 3 && (
                                    <div className={styles.taskMore}>
                                        +{columnTasks.length - 3}
                                    </div>
                                )}
                            </div>
                        </div>
                    );
                })}
            </div>
        </div>
    );
};
