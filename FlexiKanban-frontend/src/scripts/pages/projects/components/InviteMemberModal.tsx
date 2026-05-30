/**
 * @module ComponentsInvitemembermodal
 * @description Модальное окно приглашения участника в проект по email.
 */

import { useEffect, useState } from 'react';
import { TextField, Typography } from '@mui/material';

import {
    BaseModal,
    CancelButton,
    INPUT_SX,
    PrimaryButton,
} from '../../../components/modals';

import styles from './invite-member-modal.module.scss';

/** Свойства модального окна приглашения участника. */
interface InviteMemberModalProps {
    /** Состояние открытия модалки. */
    open: boolean;
    /** Обработчик закрытия модалки. */
    onClose: () => void;
    /** Обработчик отправки приглашения. */
    onInvite: (email: string) => Promise<void>;
    /** Название проекта для текстового описания. */
    projectName?: string;
}

/**
 * Отрисовывает модальное окно приглашения участника.
 * @param props - Свойства модального окна приглашения
 * @returns JSX-разметка модального окна приглашения
 */
export const InviteMemberModal = ({
    open,
    onClose,
    onInvite,
    projectName,
}: InviteMemberModalProps) => {
    const [email, setEmail] = useState('');
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState<string | null>(null);

    /**
     * Очищает draft после закрытия модалки, чтобы при повторном открытии не оставался старый email.
     */
    useEffect(() => {
        if (!open) {
            setEmail('');
            setLoading(false);
            setError(null);
        }
    }, [open]);

    /**
     * Отправляет приглашение указанному email и закрывает модалку при успехе.
     */
    const handleSubmit = async () => {
        if (!email.trim()) {
            return;
        }

        setLoading(true);
        setError(null);

        try {
            await onInvite(email);
            onClose();
        } catch (inviteError) {
            console.error(inviteError);
            setError('Не удалось отправить приглашение');
        } finally {
            setLoading(false);
        }
    };

    return (
        <BaseModal
            open={open}
            onClose={onClose}
            title="Пригласить участника"
            maxWidth="xs"
            compactActions
            contentClassName={styles.modalContent}
            actions={(
                <>
                    <CancelButton onClick={onClose} disabled={loading} />
                    <PrimaryButton
                        onClick={handleSubmit}
                        disabled={loading || !email.trim()}
                        loading={loading}
                    >
                        {loading ? 'Отправка...' : 'Отправить'}
                    </PrimaryButton>
                </>
            )}
        >
            <Typography variant="body2" className={styles.description}>
                Пригласить нового участника в <strong>{projectName || 'этот проект'}</strong> по email.
            </Typography>

            <TextField
                label="Email адрес"
                type="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                fullWidth
                required
                autoFocus
                error={Boolean(error)}
                helperText={error}
                sx={INPUT_SX}
            />
        </BaseModal>
    );
};
