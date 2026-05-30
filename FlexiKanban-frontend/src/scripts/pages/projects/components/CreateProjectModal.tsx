/**
 * @module ComponentsCreateprojectmodal
 * @description Модалка создания проекта с опциональной загрузкой аватара проекта.
 */

import { type ChangeEvent, useEffect, useRef, useState } from 'react';
import {
    Box,
    FormControlLabel,
    MenuItem,
    Switch,
    TextField,
    Typography,
} from '@mui/material';
import CloudUploadIcon from '@mui/icons-material/CloudUpload';
import DeleteIcon from '@mui/icons-material/Delete';
import InsertDriveFileIcon from '@mui/icons-material/InsertDriveFile';

import { Button } from '../../../components/button/views/button';
import {
    BaseModal,
    CancelButton,
    INPUT_SX,
    OUTLINED_BUTTON_SX,
    PrimaryButton,
    SELECT_MENU_PROPS,
} from '../../../components/modals';
import {
    PROJECT_AVATAR_FILE_CONSTRAINTS,
    canPreviewProjectAvatar,
    validateSelectedFile,
} from '../../../utils/fileValidation';

import styles from './create-project-modal.module.scss';

/**
 * Данные формы создания проекта.
 */
export interface CreateProjectData {
    /** Название проекта. */
    title: string;
    /** Описание проекта. */
    description: string;
    /** Нужно ли сразу добавить проект в избранное. */
    favorite: boolean;
    /** Частота напоминаний по задачам. */
    task_reminder_frequency: string;
    /** Выбранный файл аватара проекта. */
    avatarFile?: File;
}

/** Пропсы модалки создания проекта. */
interface CreateProjectModalProps {
    /** Признак открытого состояния модалки. */
    open: boolean;
    /** Обработчик закрытия. */
    onClose: () => void;
    /** Обработчик создания проекта. */
    onCreate: (data: CreateProjectData) => Promise<void>;
}

/**
 * Отрисовывает форму создания проекта и валидирует аватар перед отправкой.
 * @param props - Пропсы модалки создания проекта
 * @returns JSX-элемент модального окна
 */
export const CreateProjectModal = ({ open, onClose, onCreate }: CreateProjectModalProps) => {
    const [title, setTitle] = useState('');
    const [description, setDescription] = useState('');
    const [favorite, setFavorite] = useState(false);
    const [frequency, setFrequency] = useState('daily');
    const [avatarPreviewUrl, setAvatarPreviewUrl] = useState<string | null>(null);
    const [avatarFile, setAvatarFile] = useState<File | null>(null);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const fileInputRef = useRef<HTMLInputElement>(null);

    /**
     * После закрытия модалки очищает локальное состояние, так как BaseModal остаётся смонтированным.
     */
    useEffect(() => {
        if (!open) {
            setTitle('');
            setDescription('');
            setFavorite(false);
            setFrequency('daily');
            setAvatarPreviewUrl(null);
            setAvatarFile(null);
            setLoading(false);
            setError(null);

            if (fileInputRef.current) {
                fileInputRef.current.value = '';
            }
        }
    }, [open]);

    /**
     * Обрабатывает выбор файла и подготавливает превью, если формат можно показать в браузере.
     * @param event - Событие выбора файла
     */
    const handleFileChange = async (event: ChangeEvent<HTMLInputElement>) => {
        const file = event.target.files?.[0];
        if (!file) {
            return;
        }

        const validationError = await validateSelectedFile(file, PROJECT_AVATAR_FILE_CONSTRAINTS);
        if (validationError) {
            setError(validationError);
            event.target.value = '';
            return;
        }

        setError(null);
        setAvatarFile(file);

        if (!canPreviewProjectAvatar(file)) {
            setAvatarPreviewUrl(null);
            return;
        }

        const reader = new FileReader();
        reader.onloadend = () => {
            setAvatarPreviewUrl(reader.result as string);
        };
        reader.readAsDataURL(file);
    };

    /**
     * Очищает локально выбранный файл аватара и его превью.
     */
    const handleClearAvatar = () => {
        setAvatarPreviewUrl(null);
        setAvatarFile(null);
        setError(null);

        if (fileInputRef.current) {
            fileInputRef.current.value = '';
        }
    };

    /**
     * Создает проект и возвращает форму в исходное состояние после успешной отправки.
     */
    const handleCreate = async () => {
        if (!title.trim()) {
            return;
        }

        setLoading(true);

        try {
            await onCreate({
                title,
                description,
                favorite,
                task_reminder_frequency: frequency,
                avatarFile: avatarFile || undefined,
            });
            onClose();
        } catch (creationError) {
            console.error(creationError);
            setError('Не удалось создать проект');
        } finally {
            setLoading(false);
        }
    };

    return (
        <BaseModal
            open={open}
            onClose={onClose}
            title="Создать новый проект"
            maxWidth="sm"
            actions={(
                <>
                    <CancelButton onClick={onClose} disabled={loading} />
                    <PrimaryButton
                        onClick={handleCreate}
                        disabled={loading || !title.trim()}
                        loading={loading}
                    >
                        {loading ? 'Создание...' : 'Создать'}
                    </PrimaryButton>
                </>
            )}
        >
            <TextField
                label="Название"
                value={title}
                onChange={(event) => setTitle(event.target.value)}
                fullWidth
                required
                autoFocus
                error={!title.trim() && title !== ''}
                sx={INPUT_SX}
            />

            <TextField
                label="Описание"
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                fullWidth
                multiline
                rows={3}
                helperText="Необязательно"
                sx={INPUT_SX}
            />

            <Box className={styles.avatarSection}>
                <input
                    type="file"
                    accept={PROJECT_AVATAR_FILE_CONSTRAINTS.accept}
                    hidden
                    ref={fileInputRef}
                    onChange={handleFileChange}
                />

                {avatarFile ? (
                    <div className={styles.avatarPreviewRow}>
                        {avatarPreviewUrl ? (
                            <img
                                src={avatarPreviewUrl}
                                alt="Предпросмотр аватара проекта"
                                className={styles.avatarPreviewImage}
                            />
                        ) : (
                            <div className={styles.filePlaceholder}>
                                <InsertDriveFileIcon className={styles.filePlaceholderIcon} />
                            </div>
                        )}

                        <div className={styles.avatarDetails}>
                            <Typography variant="body2" noWrap className={styles.avatarFileName}>
                                {avatarFile.name}
                            </Typography>
                            <Button
                                size="small"
                                color="error"
                                startIcon={<DeleteIcon />}
                                onClick={handleClearAvatar}
                                className={styles.deleteAvatarButton}
                            >
                                Удалить
                            </Button>
                        </div>
                    </div>
                ) : (
                    <Button
                        variant="outlined"
                        startIcon={<CloudUploadIcon />}
                        onClick={() => fileInputRef.current?.click()}
                        sx={OUTLINED_BUTTON_SX}
                    >
                        Загрузить иконку
                    </Button>
                )}

                <Typography variant="caption" className={styles.avatarHint}>
                    {PROJECT_AVATAR_FILE_CONSTRAINTS.hint}
                </Typography>
            </Box>

            <TextField
                select
                label="Частота напоминаний о задачах"
                value={frequency}
                onChange={(event) => setFrequency(event.target.value)}
                fullWidth
                sx={INPUT_SX}
                SelectProps={{ MenuProps: SELECT_MENU_PROPS }}
            >
                <MenuItem value="never">Никогда</MenuItem>
                <MenuItem value="daily">Ежедневно</MenuItem>
                <MenuItem value="weekly">Еженедельно</MenuItem>
                <MenuItem value="monthly">Ежемесячно</MenuItem>
            </TextField>

            <FormControlLabel
                control={(
                    <Switch
                        checked={favorite}
                        onChange={(event) => setFavorite(event.target.checked)}
                        className={styles.switch}
                    />
                )}
                label={<Typography className={styles.switchLabel}>Добавить в избранное</Typography>}
            />

            {error && <Typography variant="body2" className={styles.errorText}>{error}</Typography>}
        </BaseModal>
    );
};
