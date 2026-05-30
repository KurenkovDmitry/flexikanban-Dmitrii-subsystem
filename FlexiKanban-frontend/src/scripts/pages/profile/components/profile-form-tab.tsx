/**
 * @module ProfileFormTab
 * @description Вкладка страницы профиля с основной формой аккаунта.
 */

import { useRef } from 'react';
import {
    Chip,
    Divider,
    FormControlLabel,
    Switch,
    TextField,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import CloudUploadIcon from '@mui/icons-material/CloudUpload';
import LockIcon from '@mui/icons-material/Lock';

import { Button } from '../../../components/button/views/button';
import { SecureAvatar } from '../../../components/SecureAvatar';
import { PROFILE_AVATAR_FILE_CONSTRAINTS } from '../../../utils/fileValidation';
import { isDefaultAvatarUrl } from '../../../utils/mediaUrl';
import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileFormTabProps } from '../types/profile';

import styles from './profile-form-tab.module.scss';

/**
 * Отрисовывает вкладку профиля с аватаром, полями формы и настройками безопасности.
 * @param props - Данные и обработчики формы профиля
 * @returns JSX-элемент вкладки профиля
 */
export const ProfileFormTab = ({
    formData,
    displayAvatarUrl,
    selectedAvatarPreviewUrl,
    avatarFile,
    isLoading,
    fieldErrors,
    onChange,
    onToggle,
    onFileChange,
    onClearSelectedAvatarFile,
    onSubmit,
    onRemoveAvatar,
}: ProfileFormTabProps) => {
    const fileInputRef = useRef<HTMLInputElement>(null);
    const hasCurrentAvatar = Boolean(formData.avatarUrl.trim()) && !isDefaultAvatarUrl(formData.avatarUrl);
    const hasFieldErrors = Object.values(fieldErrors).some(Boolean);

    /**
     * Очищает локально выбранный файл и сбрасывает значение input.
     */
    const handleClearFileSelection = () => {
        onClearSelectedAvatarFile();

        if (fileInputRef.current) {
            fileInputRef.current.value = '';
        }
    };

    return (
        <form className={styles.form} onSubmit={onSubmit}>
            {formData.locked && (
                <div className={styles.statusRow}>
                    <Chip
                        icon={<LockIcon />}
                        label={PROFILE_PAGE_TEXT.lockedAccountLabel}
                        size="small"
                        variant="outlined"
                        className={styles.lockedChip}
                    />
                </div>
            )}

            <div className={styles.avatarSection}>
                <SecureAvatar
                    src={displayAvatarUrl}
                    alt={formData.name}
                    className={styles.avatar}
                />
            </div>

            <div className={styles.uploadSection}>
                <input
                    type="file"
                    accept={PROFILE_AVATAR_FILE_CONSTRAINTS.accept}
                    hidden
                    ref={fileInputRef}
                    onChange={onFileChange}
                />

                {avatarFile ? (
                    <div className={styles.previewRow}>
                        <img
                            src={selectedAvatarPreviewUrl}
                            alt="Предпросмотр нового аватара"
                            className={styles.previewImage}
                        />
                        <div className={styles.previewText}>
                            <p className={styles.previewTitle}>{PROFILE_PAGE_TEXT.selectedAvatarLabel}</p>
                            <Button
                                type="button"
                                size="small"
                                themeColor="cancel"
                                className={styles.clearSelectionButton}
                                onClick={handleClearFileSelection}
                            >
                                {PROFILE_PAGE_TEXT.clearSelectedAvatarLabel}
                            </Button>
                        </div>
                    </div>
                ) : (
                    <div className={styles.uploadActions}>
                        {hasCurrentAvatar && (
                            <Button
                                type="button"
                                variant="text"
                                size="small"
                                startIcon={<DeleteIcon />}
                                className={styles.removeAvatarButton}
                                onClick={onRemoveAvatar}
                            >
                                {PROFILE_PAGE_TEXT.removeAvatarLabel}
                            </Button>
                        )}
                        <Button
                            type="button"
                            variant="outlined"
                            startIcon={<CloudUploadIcon />}
                            className={styles.uploadButton}
                            onClick={() => fileInputRef.current?.click()}
                        >
                            { hasCurrentAvatar?  PROFILE_PAGE_TEXT.changeAvatarLabel : PROFILE_PAGE_TEXT.uploadAvatarLabel}
                        </Button>
                    </div>
                )}

                <p className={styles.uploadHint}>{PROFILE_AVATAR_FILE_CONSTRAINTS.hint}</p>
            </div>

            <TextField
                fullWidth
                label="Имя пользователя"
                name="name"
                value={formData.name}
                onChange={onChange}
                required
                variant="outlined"
                error={Boolean(fieldErrors.name)}
                helperText={fieldErrors.name}
            />

            <TextField
                fullWidth
                label={PROFILE_PAGE_TEXT.newPasswordLabel}
                type="password"
                name="newPassword"
                value={formData.newPassword}
                onChange={onChange}
                variant="outlined"
                autoComplete="new-password"
                error={Boolean(fieldErrors.newPassword)}
                helperText={fieldErrors.newPassword}
            />

            <TextField
                fullWidth
                label={PROFILE_PAGE_TEXT.confirmNewPasswordLabel}
                type="password"
                name="confirmNewPassword"
                value={formData.confirmNewPassword}
                onChange={onChange}
                variant="outlined"
                autoComplete="new-password"
                error={Boolean(fieldErrors.confirmNewPassword)}
                helperText={fieldErrors.confirmNewPassword}
            />

            <TextField
                fullWidth
                label="Email"
                type="email"
                name="email"
                value={formData.email}
                onChange={onChange}
                variant="outlined"
                error={Boolean(fieldErrors.email)}
                InputProps={{
                    readOnly: true,
                }}
            />

            <Divider className={styles.divider} />

            <div className={styles.settingsSection}>
                <p className={styles.sectionTitle}>{PROFILE_PAGE_TEXT.securitySettingsTitle}</p>

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={formData.safeMode}
                            onChange={() => onToggle('safeMode')}
                            className={styles.switch}
                        />
                    )}
                    label={(
                        <div className={styles.switchText}>
                            <p className={styles.switchTitle}>{PROFILE_PAGE_TEXT.safeModeTitle}</p>
                            <p className={styles.switchDescription}>{PROFILE_PAGE_TEXT.safeModeDescription}</p>
                        </div>
                    )}
                />

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={formData.marketingNewsletterSubscribed}
                            onChange={() => onToggle('marketingNewsletterSubscribed')}
                            className={styles.switch}
                        />
                    )}
                    label={(
                        <div className={styles.switchText}>
                            <p className={styles.switchTitle}>{PROFILE_PAGE_TEXT.newsletterTitle}</p>
                            <p className={styles.switchDescription}>{PROFILE_PAGE_TEXT.newsletterDescription}</p>
                        </div>
                    )}
                />

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={formData.technicalNewsletterSubscribed}
                            onChange={() => onToggle('technicalNewsletterSubscribed')}
                            className={styles.switch}
                        />
                    )}
                    label={(
                        <div className={styles.switchText}>
                            <p className={styles.switchTitle}>{PROFILE_PAGE_TEXT.technicalNewsletterTitle}</p>
                            <p className={styles.switchDescription}>{PROFILE_PAGE_TEXT.technicalNewsletterDescription}</p>
                        </div>
                    )}
                />
            </div>

            <Button
                fullWidth
                type="submit"
                variant="contained"
                disabled={isLoading || hasFieldErrors}
                className={styles.submitButton}
            >
                {isLoading ? PROFILE_PAGE_TEXT.submitLoadingLabel : PROFILE_PAGE_TEXT.submitIdleLabel}
            </Button>
        </form>
    );
};
