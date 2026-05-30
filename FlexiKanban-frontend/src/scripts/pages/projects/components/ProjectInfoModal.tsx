/**
 * @module ComponentsProjectinfomodal
 * @description Модальное окно с подробной информацией о проекте и владельце.
 */

import { CircularProgress, Divider, Grid, Typography } from '@mui/material';

import type { Project } from '../types/project';
import { useProjectOwnerProfile } from '../hooks/useProjectOwnerProfile';
import { BaseModal, CloseButton } from '../../../components/modals';
import { SecureAvatar } from '../../../components/SecureAvatar';
import { SecureImage } from '../../../components/SecureImage';

import styles from './project-info-modal.module.scss';

/** Запасной аватар проекта при отсутствии пользовательской иконки. */
const DEFAULT_PROJECT_ICON = 'https://cdn-icons-png.flaticon.com/512/1087/1087927.png';

/** Свойства модального окна с информацией о проекте. */
interface ProjectInfoModalProps {
    /** Состояние открытия модального окна. */
    open: boolean;
    /** Коллбэк закрытия модального окна. */
    onClose: () => void;
    /** Текущий выбранный проект. */
    project: Project | null;
}

/**
 * Отрисовывает модальное окно с деталями выбранного проекта.
 * @param props - Свойства модального окна
 * @returns JSX-разметка модального окна или `null`, если проект не выбран
 */
export const ProjectInfoModal = ({ open, onClose, project }: ProjectInfoModalProps) => {
    const { ownerProfile, ownerLoading } = useProjectOwnerProfile({ open, project });

    if (!project) {
        return null;
    }

    return (
        <BaseModal
            open={open}
            onClose={onClose}
            title="Информация о проекте"
            maxWidth="sm"
            compactActions
            contentClassName={styles.modalContent}
            actions={<CloseButton onClick={onClose} />}
        >
            <div className={styles.content}>
                <Grid container spacing={2}>
                    <Grid item xs={12}>
                        <div className={styles.heroRow}>
                            <SecureImage
                                src={project.avatar_url || ''}
                                fallback={DEFAULT_PROJECT_ICON}
                                alt=""
                                className={styles.projectAvatar}
                            />

                            <div className={styles.headlineGroup}>
                                <Typography variant="subtitle2" className={styles.fieldLabel}>
                                    Название
                                </Typography>
                                <Typography variant="body1" className={styles.projectTitle}>
                                    {project.title}
                                </Typography>
                            </div>
                        </div>
                    </Grid>

                    <Grid item xs={12}>
                        <Typography variant="subtitle2" className={styles.fieldLabel}>
                            Описание
                        </Typography>
                        <Typography variant="body1" className={styles.fieldValue}>
                            {project.comment || 'Описание отсутствует.'}
                        </Typography>
                    </Grid>

                    {project.subproject_context && (
                        <>
                            <Grid item xs={12}>
                                <Typography variant="subtitle2" className={styles.fieldLabel}>
                                    Контекст подпроекта
                                </Typography>
                                <div className={styles.contextCard}>
                                    <Typography variant="body2" className={styles.contextTitle}>
                                        Задача: {project.subproject_context.parent_task_title}
                                    </Typography>
                                    <Typography variant="body2" className={styles.contextMeta}>
                                        Доска: {project.subproject_context.parent_board_title}
                                    </Typography>
                                    <Typography variant="body2" className={styles.contextMeta}>
                                        Проект: {project.subproject_context.parent_project_title}
                                    </Typography>
                                </div>
                            </Grid>

                            <Grid item xs={12}>
                                <Divider className={styles.divider} />
                            </Grid>
                        </>
                    )}

                    <Grid item xs={6}>
                        <Typography variant="subtitle2" className={styles.fieldLabel}>
                            Дата создания
                        </Typography>
                        <Typography variant="body2" className={styles.fieldValue}>
                            {project.created_at
                                ? new Date(project.created_at).toLocaleDateString('ru-RU')
                                : 'Дата не указана'}
                        </Typography>
                    </Grid>

                    <Grid item xs={6}>
                        <Typography variant="subtitle2" className={styles.fieldLabel}>
                            Владелец
                        </Typography>

                        {ownerLoading ? (
                            <CircularProgress size={20} className={styles.ownerLoading} />
                        ) : ownerProfile ? (
                            <div className={styles.ownerRow}>
                                <SecureAvatar
                                    src={ownerProfile.avatar_url}
                                    alt={ownerProfile.display_name}
                                    className={styles.ownerAvatar}
                                />
                                <Typography variant="body2" className={styles.ownerName}>
                                    {ownerProfile.display_name || 'Без имени'}
                                </Typography>
                            </div>
                        ) : (
                            <Typography variant="body2" className={styles.codeValue}>
                                {project.user_id ?? project.owner_id ?? 'Не указан'}
                            </Typography>
                        )}
                    </Grid>

                    <Grid item xs={12}>
                        <Divider className={styles.divider} />
                    </Grid>

                    <Grid item xs={12}>
                        <Typography variant="subtitle2" className={styles.fieldLabel}>
                            ID проекта
                        </Typography>
                        <Typography variant="body2" className={styles.codeValue}>
                            {project.id}
                        </Typography>
                    </Grid>
                </Grid>
            </div>
        </BaseModal>
    );
};
