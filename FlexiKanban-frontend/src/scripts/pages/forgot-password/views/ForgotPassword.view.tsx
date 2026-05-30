/**
 * @module ViewsForgotpasswordView
 * @description Компонент представления и UI-структура соответствующей части приложения.
 */

import { Alert } from '@mui/material';
import { motion } from 'framer-motion';
import type { ForgotPasswordViewProps } from '../types/forgot-password';

import { AuthPageShell } from '../../../components/auth/views/auth-page-shell';
import { Button } from '../../../components/button/views/button';
import { InputField } from '../../../components/input-field/views/input-field';

import styles from './forgotPassword.module.scss';

/**
 * Компонент ForgotPasswordView.
 */
export const ForgotPasswordView = ({
    title,
    description,
    email,
    isLoading,
    isSubmitted,
    generalError,
    handleSubmit,
    submitLabel,
    backToLoginLabel,
    successMessagePrefix,
    successMessageSuffix,
    onEmailChange,
    onNavigateToLogin,
}: ForgotPasswordViewProps) => {
    return (
        <motion.div
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.35 }}
        >
            <AuthPageShell title={title} onSubmit={isSubmitted ? undefined : handleSubmit}>
                {isSubmitted ? (
                    <motion.div
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        transition={{ duration: 0.3 }}
                    >
                        <Alert severity="success" variant="standard" className={styles.alertSuccess}>
                            {successMessagePrefix} <strong>{email}</strong>. {successMessageSuffix}
                        </Alert>
                        <div className="auth-links">
                            <Button variant="text" type="button" onClick={onNavigateToLogin}>
                                {backToLoginLabel}
                            </Button>
                        </div>
                    </motion.div>
                ) : (
                    <>
                        <p className={styles.description}>
                            {description}
                        </p>

                        <InputField
                            type="email"
                            label="Email"
                            value={email}
                            onChange={(event) => onEmailChange(event.target.value)}
                            required
                        />

                        {generalError && (
                            <Alert severity="error" variant="standard" className={styles.alertError}>
                                {generalError}
                            </Alert>
                        )}

                        <Button loading={isLoading} type="submit" fullWidth>
                            {submitLabel}
                        </Button>

                        <div className="auth-links">
                            <Button variant="text" type="button" onClick={onNavigateToLogin}>
                                {backToLoginLabel}
                            </Button>
                        </div>
                    </>
                )}
            </AuthPageShell>
        </motion.div>
    );
};
