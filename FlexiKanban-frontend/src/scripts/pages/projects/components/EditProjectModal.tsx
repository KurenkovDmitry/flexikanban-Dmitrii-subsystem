/**
 * @module ComponentsEditprojectmodal
 * @description Модальное окно редактирования проекта с возможностью сменить или удалить аватар.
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

import type { Project } from '../types/project';
import { projectsApi } from '../api/projects';
import {
    BaseModal,
    CancelButton,
    INPUT_SX,
    OUTLINED_BUTTON_SX,
    PrimaryButton,
    SELECT_MENU_PROPS,
} from '../../../components/modals';
import { Button } from '../../../components/button/views/button';
import { SecureImage } from '../../../components/SecureImage';
import {
    PROJECT_AVATAR_FILE_CONSTRAINTS,
    canPreviewProjectAvatar,
    validateSelectedFile,
} from '../../../utils/fileValidation';
import { useToast } from '../../../context/useToast';

import styles from './edit-project-modal.module.scss';

/** Запасная иконка проекта при отсутствии аватара. */
const DEFAULT_PROJECT_ICON = 'https://cdn-icons-png.flaticon.com/512/1087/1087927.png';

/** Свойства модального окна редактирования проекта. */
interface EditProjectModalProps {
    /** Состояние открытия модалки. */
    open: boolean;
    /** Обработчик закрытия модалки. */
    onClose: () => void;
    /** Редактируемый проект. */
    project: Project | null;
    /**
     * Обработчик сохранения текстовых полей проекта.
     * Сохранение аватара выполняется отдельными запросами внутри компонента.
     */
    onSave: (id: string, updates: Partial<Project>) => Promise<void>;
}

/**
 * Отрисовывает модалку редактирования проекта с локальным управлением секцией аватара.
 * @param props - Свойства модального окна
 * @returns JSX-элемент модального окна или `null`, если проект не передан
 */
export const EditProjectModal = ({ open, onClose, project, onSave }: EditProjectModalProps) => {
    const { addToast } = useToast();
    const fileInputRef = useRef<HTMLInputElement>(null);

    const [title, setTitle] = useState('');
    const [description, setDescription] = useState('');
    const [favorite, setFavorite] = useState(false);
    const [frequency, setFrequency] = useState('daily');
    const [loading, setLoading] = useState(false);
    const [avatarFile, setAvatarFile] = useState<File | null>(null);
    const [avatarPreviewUrl, setAvatarPreviewUrl] = useState<string | null>(null);
    const [avatarRemoved, setAvatarRemoved] = useState(false);
    const [savedAvatarUrl, setSavedAvatarUrl] = useState('');

    /**
     * При открытии или смене проекта синхронизирует локальное состояние формы.
     */
    useEffect(() => {
        if (!open || !project) {
            return;
        }

        setTitle(project.title);
        setDescription(project.comment || '');
        setFavorite(project.favorite || false);
        setFrequency(project.task_reminder_frequency || 'daily');
        setAvatarFile(null);
        setAvatarPreviewUrl(null);
        setAvatarRemoved(false);
        setSavedAvatarUrl(project.avatar_url || '');

        if (fileInputRef.current) {
            fileInputRef.current.value = '';
        }
    }, [open, project]);

    /**
     * Сбрасывает локально выбранный, но еще не сохраненный файл аватара.
     */
    const resetSelectedAvatar = () => {
        setAvatarFile(null);
        setAvatarPreviewUrl(null);

        if (fileInputRef.current) {
            fileInputRef.current.value = '';
        }
    };

    /**
     * Обрабатывает выбор нового файла аватара и валидирует его перед сохранением.
     * @param event - Событие выбора файла
     */
    const handleFileChange = async (event: ChangeEvent<HTMLInputElement>) => {
        const input = event.target;
        const file = input.files?.[0];
        if (!file) {
            return;
        }

        const validationError = await validateSelectedFile(file, PROJECT_AVATAR_FILE_CONSTRAINTS);
        if (validationError) {
            addToast(validationError, 'error');
            input.value = '';
            return;
        }

        setAvatarFile(file);
        setAvatarRemoved(false);

        if (!canPreviewProjectAvatar(file)) {
            setAvatarPreviewUrl(null);
            return;
        }

        const reader = new FileReader();
        reader.onloadend = () => setAvatarPreviewUrl(reader.result as string);
        reader.readAsDataURL(file);
    };

    /**
     * Отменяет локально выбранный новый файл аватара.
     */
    const handleCancelSelectedAvatar = () => {
        resetSelectedAvatar();
    };

    /**
     * Помечает текущий аватар проекта как удаляемый при следующем сохранении.
     */
    const handleRemoveCurrentAvatar = () => {
        resetSelectedAvatar();
        setAvatarRemoved(true);
    };

    /**
     * Отменяет ранее запланированное удаление текущего аватара.
     */
    const handleUndoRemove = () => {
        setAvatarRemoved(false);
    };

    /**
     * Сохраняет изменения проекта и отдельно применяет операции с аватаром.
     */
    const handleSave = async () => {
        if (!project) {
            return;
        }

        setLoading(true);

        try {
            let nextSavedAvatarUrl = savedAvatarUrl;

            if (avatarRemoved && savedAvatarUrl) {
                await projectsApi.deleteAvatar(project.id);
                nextSavedAvatarUrl = '';
                setSavedAvatarUrl('');
                setAvatarRemoved(false);
            } else if (avatarFile) {
                nextSavedAvatarUrl = await projectsApi.uploadAvatar(project.id, avatarFile);
                setSavedAvatarUrl(nextSavedAvatarUrl);
                setAvatarRemoved(false);
                resetSelectedAvatar();
            }

            await onSave(project.id, {
                title,
                comment: description,
                favorite,
                task_reminder_frequency: frequency,
                avatar_url: nextSavedAvatarUrl || undefined,
            });

            onClose();
        } catch (saveError) {
            console.error('Не удалось обновить проект', saveError);
            if (avatarFile || avatarRemoved) {
                addToast('Не удалось сохранить аватар проекта', 'error');
            }
        } finally {
            setLoading(false);
        }
    };

    if (!project) {
        return null;
    }

    const hasExistingAvatar = Boolean(savedAvatarUrl);
    const hasPendingChanges = Boolean(avatarFile) || avatarRemoved;
    const savedAvatarSrc = avatarRemoved ? '' : savedAvatarUrl;

    return (
        <BaseModal
            open={open}
            onClose={onClose}
            title="Редактировать проект"
            maxWidth="sm"
            actions={(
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
            )}
        >
            <TextField
                label="Название"
                value={title}
                onChange={(event) => setTitle(event.target.value)}
                fullWidth
                required
                sx={INPUT_SX}
            />

            <TextField
                label="Описание"
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                fullWidth
                multiline
                rows={3}
                helperText="Описание"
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

                <div className={styles.avatarLayout}>
                    <div className={styles.previewFrame}>
                        {avatarFile && avatarPreviewUrl ? (
                            <img
                                src={avatarPreviewUrl}
                                alt="Предпросмотр аватара"
                                className={styles.previewImage}
                            />
                        ) : avatarFile ? (
                            <InsertDriveFileIcon className={styles.previewFileIcon} />
                        ) : (
                            <SecureImage
                                src={savedAvatarSrc}
                                fallback={DEFAULT_PROJECT_ICON}
                                alt=""
                                className={styles.previewImage}
                            />
                        )}
                    </div>

                    <div className={styles.controlsColumn}>
                        <Typography variant="subtitle2" className={styles.sectionTitle}>
                            Аватар проекта
                        </Typography>

                        {avatarFile ? (
                            <>
                                <Typography variant="caption" noWrap title={avatarFile.name} className={styles.fileName}>
                                    Новый файл: {avatarFile.name}
                                </Typography>
                                <div className={styles.actionsRow}>
                                    <Button
                                        size="small"
                                        variant="outlined"
                                        startIcon={<CloudUploadIcon />}
                                        onClick={() => fileInputRef.current?.click()}
                                        sx={OUTLINED_BUTTON_SX}
                                    >
                                        Другой файл
                                    </Button>
                                    <Button
                                        size="small"
                                        themeColor='cancel'
                                        onClick={handleCancelSelectedAvatar}
                                        className={styles.dangerButton}
                                    >
                                        Отменить
                                    </Button>
                                </div>
                            </>
                        ) : avatarRemoved ? (
                            <>
                                <Typography variant="caption" className={styles.statusError}>
                                    Аватар будет удален после сохранения
                                </Typography>
                                <div className={styles.actionsRow}>
                                    <Button
                                        size="small"
                                        variant="outlined"
                                        themeColor='cancel'
                                        onClick={handleUndoRemove}
                                        sx={OUTLINED_BUTTON_SX}
                                    >
                                        Отменить удаление
                                    </Button>
                                    <Button
                                        size="small"
                                        variant="outlined"
                                        startIcon={<CloudUploadIcon />}
                                        onClick={() => fileInputRef.current?.click()}
                                        sx={OUTLINED_BUTTON_SX}
                                    >
                                        Загрузить Фото
                                    </Button>
                                </div>
                            </>
                        ) : (
                            <div className={styles.actionsRow}>
                                <Button
                                    size="small"
                                    variant="outlined"
                                    startIcon={<CloudUploadIcon />}
                                    onClick={() => fileInputRef.current?.click()}
                                    sx={OUTLINED_BUTTON_SX}
                                >
                                    {hasExistingAvatar ? 'Сменить' : 'Загрузить'}
                                </Button>
                                {hasExistingAvatar && (
                                    <Button
                                        type='button'
                                        variant='text'
                                        size="small"
                                        className={styles.removeAvatarButton}
                                        startIcon={<DeleteIcon />}
                                        onClick={handleRemoveCurrentAvatar}
                                    >
                                        Удалить
                                    </Button>
                                )}
                            </div>
                        )}

                        <Typography
                            variant="caption"
                            className={`${styles.hintText} ${hasPendingChanges ? styles.hintHidden : ''}`}
                        >
                            {PROJECT_AVATAR_FILE_CONSTRAINTS.hint}
                        </Typography>
                    </div>
                </div>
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
                label={<Typography className={styles.switchLabel}>Избранное</Typography>}
            />
        </BaseModal>
    );
};
