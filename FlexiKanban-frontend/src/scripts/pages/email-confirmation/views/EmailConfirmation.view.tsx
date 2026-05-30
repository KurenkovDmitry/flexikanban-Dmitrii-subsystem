/**
 * @module ViewsEmailconfirmationView
 * @description Компонент представления и UI-структура соответствующей части приложения.
 */

import { Alert, CircularProgress } from '@mui/material';
import { AnimatePresence, motion } from 'framer-motion';
import type { EmailConfirmationViewProps } from '../types/email-confirmation';

import { AuthPageShell } from '../../../components/auth/views/auth-page-shell';
import { Button } from '../../../components/button/views/button';

import styles from './emailConfirmation.module.scss';

/**
 * Компонент EmailConfirmationView.
 */
export const EmailConfirmationView = ({
    title,
    status,
    loadingMessage,
    successMessage,
    errorMessage,
    noTokenMessage,
    successActionLabel,
    fallbackActionLabel,
    onNavigateToLogin,
}: EmailConfirmationViewProps) => {
    return (
        <AuthPageShell title={title}>
            <AnimatePresence mode="wait">
                {status === 'loading' && (
                    <motion.div
                        key="loading"
                        className={styles.status}
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        exit={{ opacity: 0 }}
                    >
                        <CircularProgress size={40} className={styles.spinner} />
                        <p>{loadingMessage}</p>
                    </motion.div>
                )}

                {status === 'success' && (
                    <motion.div
                        key="success"
                        initial={{ opacity: 0, y: 12 }}
                        animate={{ opacity: 1, y: 0 }}
                        transition={{ duration: 0.3 }}
                    >
                        <Alert severity="success" variant="standard" className={styles.alertSuccess}>
                            {successMessage}
                        </Alert>
                        <Button variant="text" onClick={onNavigateToLogin}>
                            {successActionLabel}
                        </Button>
                    </motion.div>
                )}

                {status === 'error' && (
                    <motion.div
                        key="error"
                        initial={{ opacity: 0, y: 12 }}
                        animate={{ opacity: 1, y: 0 }}
                        transition={{ duration: 0.3 }}
                    >
                        <Alert severity="error" variant="standard" className={styles.alertError}>
                            {errorMessage}
                        </Alert>
                        <Button variant="text" onClick={onNavigateToLogin}>
                            {fallbackActionLabel}
                        </Button>
                    </motion.div>
                )}

                {status === 'no-token' && (
                    <motion.div
                        key="no-token"
                        initial={{ opacity: 0, y: 12 }}
                        animate={{ opacity: 1, y: 0 }}
                        transition={{ duration: 0.3 }}
                    >
                        <Alert severity="warning" variant="standard" className={styles.alertWarning}>
                            {noTokenMessage}
                        </Alert>
                        <Button variant="text" onClick={onNavigateToLogin}>
                            {fallbackActionLabel}
                        </Button>
                    </motion.div>
                )}
            </AnimatePresence>
        </AuthPageShell>
    );
};
