/**
 * @module ViewsProjectInvitationView
 * @description Компонент представления страницы приглашения в проект.
 */

import { Alert, CircularProgress } from '@mui/material';
import { AnimatePresence, motion } from 'framer-motion';

import { Button } from '../../../components/button/views/button';
import type { ProjectInvitationViewProps } from '../types/project-invitation';

import styles from './projectInvitation.module.scss';

/**
 * Компонент ProjectInvitationView.
 * Получает все данные и callbacks через props из presenter-хука.
 */
export const ProjectInvitationView = ({
    title,
    eyebrowLabel,
    description,
    status,
    loadingMessage,
    loadingNote,
    authRequiredMessage,
    authRequiredPrimaryActionLabel,
    authRequiredSecondaryActionLabel,
    errorMessage,
    noTokenMessage,
    fallbackActionLabel,
    onNavigateToLogin,
    onNavigateToInvitationLogin,
    onFallbackAction,
}: ProjectInvitationViewProps) => {
    return (
        <div className="auth-container">
            <motion.div
                initial={{ opacity: 0, y: 16 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.35 }}
            >
                <div className={styles.header}>
                    <div className={styles.eyebrow}>{eyebrowLabel}</div>
                </div>
                <h2>{title}</h2>
                <p className={styles.description}>
                    {description}
                </p>

                <AnimatePresence mode="wait">
                    {status === 'loading' && (
                        <motion.div
                            key="loading"
                            className={`${styles.status} ${styles.panel}`}
                            initial={{ opacity: 0 }}
                            animate={{ opacity: 1 }}
                            exit={{ opacity: 0 }}
                        >
                            <CircularProgress size={40} className={styles.spinner} />
                            <p>{loadingMessage}</p>
                            <p className={styles.loadingNote}>
                                {loadingNote}
                            </p>
                        </motion.div>
                    )}

                    {status === 'auth-required' && (
                        <motion.div
                            key="auth-required"
                            className={styles.panel}
                            initial={{ opacity: 0, y: 12 }}
                            animate={{ opacity: 1, y: 0 }}
                            transition={{ duration: 0.3 }}
                        >
                            <Alert severity="info" variant="standard" className={styles.alertInfo}>
                                {authRequiredMessage}
                            </Alert>
                            <Button fullWidth onClick={onNavigateToInvitationLogin}>
                                {authRequiredPrimaryActionLabel}
                            </Button>
                            <div className={`auth-links ${styles.actions}`}>
                                <Button variant="text" onClick={onNavigateToLogin}>
                                    {authRequiredSecondaryActionLabel}
                                </Button>
                            </div>
                        </motion.div>
                    )}

                    {status === 'error' && (
                        <motion.div
                            key="error"
                            className={styles.panel}
                            initial={{ opacity: 0, y: 12 }}
                            animate={{ opacity: 1, y: 0 }}
                            transition={{ duration: 0.3 }}
                        >
                            <Alert severity="error" variant="standard" className={styles.alertError}>
                                {errorMessage}
                            </Alert>
                            <Button fullWidth onClick={onFallbackAction}>
                                {fallbackActionLabel}
                            </Button>
                        </motion.div>
                    )}

                    {status === 'no-token' && (
                        <motion.div
                            key="no-token"
                            className={styles.panel}
                            initial={{ opacity: 0, y: 12 }}
                            animate={{ opacity: 1, y: 0 }}
                            transition={{ duration: 0.3 }}
                        >
                            <Alert severity="warning" variant="standard" className={styles.alertWarning}>
                                {noTokenMessage}
                            </Alert>
                            <Button fullWidth onClick={onFallbackAction}>
                                {fallbackActionLabel}
                            </Button>
                        </motion.div>
                    )}
                </AnimatePresence>
            </motion.div>
        </div>
    );
};
