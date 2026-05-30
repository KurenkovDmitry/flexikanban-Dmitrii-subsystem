/**
 * @module ViewsResetpasswordView
 * @description Компонент представления и UI-структура соответствующей части приложения.
 */

import { Alert } from '@mui/material';
import { motion } from 'framer-motion';
import type { ResetPasswordViewProps } from '../types/reset-password';

import { AuthPageShell } from '../../../components/auth/views/auth-page-shell';
import { Button } from '../../../components/button/views/button';
import { InputField } from '../../../components/input-field/views/input-field';

import styles from './resetPassword.module.scss';

/**
 * Компонент ResetPasswordView.
 */
export const ResetPasswordView = ({
    title,
    password,
    confirmPassword,
    isLoading,
    isSuccess,
    generalError,
    tokenMissing,
    passwordLabel,
    confirmPasswordLabel,
    submitLabel,
    successMessage,
    successActionLabel,
    fallbackActionLabel,
    tokenMissingMessage,
    onPasswordChange,
    onConfirmPasswordChange,
    handleSubmit,
    onNavigateToLogin,
}: ResetPasswordViewProps) => {
    return (
        <motion.div
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.35 }}
        >
            <AuthPageShell title={title}>
                {tokenMissing && !isSuccess && (
                    <Alert severity="error" variant="standard" className={styles.alertErrorPrimary}>
                        {tokenMissingMessage}
                    </Alert>
                )}

                {isSuccess ? (
                    <motion.div
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        transition={{ duration: 0.3 }}
                    >
                        <Alert severity="success" variant="standard" className={styles.alertSuccess}>
                            {successMessage}
                        </Alert>
                        <Button variant="text" onClick={onNavigateToLogin}>
                            {successActionLabel}
                        </Button>
                    </motion.div>
                ) : (
                    <form onSubmit={handleSubmit}>
                        <InputField
                            type="password"
                            label={passwordLabel}
                            value={password}
                            onChange={(event) => onPasswordChange(event.target.value)}
                            required
                            disabled={tokenMissing}
                        />
                        <InputField
                            type="password"
                            label={confirmPasswordLabel}
                            value={confirmPassword}
                            onChange={(event) => onConfirmPasswordChange(event.target.value)}
                            required
                            disabled={tokenMissing}
                        />

                        {generalError && (
                            <Alert
                                severity="error"
                                variant="standard"
                                className={styles.alertErrorInline}
                            >
                                {generalError}
                            </Alert>
                        )}

                        <Button loading={isLoading} disabled={tokenMissing} type="submit" fullWidth>
                            {submitLabel}
                        </Button>

                        <div className="auth-links">
                            <Button variant="text" type="button" onClick={onNavigateToLogin}>
                                {fallbackActionLabel}
                            </Button>
                        </div>
                    </form>
                )}
            </AuthPageShell>
        </motion.div>
    );
};
