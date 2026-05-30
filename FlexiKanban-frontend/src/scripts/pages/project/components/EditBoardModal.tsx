/**
 * @module ComponentsEditboardmodal
 * @description Модальное окно редактирования доски проекта.
 */

import { useEffect, useState } from 'react';
import { TextField } from '@mui/material';
import { Board } from '../../../types/board';
import {
    BaseModal,
    CancelButton,
    INPUT_SX,
    PrimaryButton,
} from '../../../components/modals';

/** Свойства модального окна редактирования доски. */
interface EditBoardModalProps {
    /** Признак открытия модалки. */
    open: boolean;
    /** Закрывает модальное окно. */
    onClose: () => void;
    /** Редактируемая доска. */
    board: Board | null;
    /** Сохраняет изменения доски. */
    onSave: (boardId: string, updates: Partial<Board>) => Promise<void>;
}

/**
 * Отрисовывает модалку редактирования доски и синхронизирует локальный draft при повторном открытии.
 * @param props - Свойства модального окна
 * @returns JSX модального окна редактирования доски или `null`, если доска не передана
 */
export const EditBoardModal = ({ open, onClose, board, onSave }: EditBoardModalProps) => {
    const [title, setTitle] = useState('');
    const [comment, setComment] = useState('');
    const [loading, setLoading] = useState(false);

    /**
     * При каждом открытии модалки пересобирает локальный draft из актуальных данных доски.
     */
    useEffect(() => {
        if (!open || !board) {
            return;
        }

        setTitle(board.title);
        setComment(board.comment || '');
        setLoading(false);
    }, [open, board]);

    /**
     * Сохраняет изменения доски и закрывает модалку после успешного ответа.
     */
    const handleSave = async () => {
        if (!board) return;
        setLoading(true);
        try {
            await onSave(board.id, { title, comment });
            onClose();
        } catch (error) {
            console.error('Не удалось обновить доску', error);
        } finally {
            setLoading(false);
        }
    };

    if (!board) return null;

    return (
        <BaseModal
            open={open}
            onClose={onClose}
            title="Редактировать Доску"
            maxWidth="sm"
            actions={
                <>
                    <CancelButton onClick={onClose} disabled={loading} />
                    <PrimaryButton
                        onClick={handleSave}
                        disabled={loading || !title.trim()}
                        loading={loading}
                    >
                        {loading ? 'Сохранение...' : 'Сохранить'}
                    </PrimaryButton>
                </>
            }
        >
            <TextField
                label="Название"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                fullWidth
                required
                sx={INPUT_SX}
            />
            <TextField
                label="Описание"
                value={comment}
                onChange={(e) => setComment(e.target.value)}
                fullWidth
                multiline
                rows={3}
                sx={INPUT_SX}
            />
        </BaseModal>
    );
};
