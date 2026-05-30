/**
 * @module ViewsRegister
 * @description Компонент представления и UI-структура соответствующей части приложения.
 */

import type { RegisterFieldViewModel, RegisterViewProps } from '../types/register';

import { AuthPageShell } from '../../../components/auth/views/auth-page-shell';
import { Button } from '../../../components/button/views/button';
import { ValidatedInputField } from '../../../components/input-field/views/validated-input-field';

import styles from './register.module.scss';

/**
 * Компонент RegisterView.
 * @param {RegisterViewProps} props - Данные и обработчики формы регистрации
 * @returns {JSX.Element} Разметка страницы регистрации
 */
export const RegisterView = ({
    title,
    fields,
    generalError,
    loading,
    handleSubmit,
    submitLabel,
    loginLinkLabel,
    onNavigateToLogin,
    consent,
}: RegisterViewProps) => {
    return (
        <AuthPageShell title={title} onSubmit={handleSubmit}>
            {fields.map((field: RegisterFieldViewModel) => (
                <ValidatedInputField
                    key={field.name}
                    type={field.type}
                    label={field.label}
                    value={field.value}
                    onChange={(e) => field.onChange(e.target.value)}
                    error={field.error}
                    required={field.required}
                    onBlurValidate={field.onBlurValidate}
                />
            ))}

            {generalError && <div className="error-message">{generalError}</div>}

            <p className={styles['consent-text']}>
                {consent.prefix}{' '}
                <a href={consent.agreement.path} target="_blank" rel="noopener noreferrer" className={styles['consent-link']}>
                    {consent.agreement.label}
                </a>{' '}
                {consent.between}{' '}
                <a href={consent.policy.path} target="_blank" rel="noopener noreferrer" className={styles['consent-link']}>
                    {consent.policy.label}
                </a>
            </p>

            <Button loading={loading} type="submit" fullWidth>
                {submitLabel}
            </Button>

            <div className="auth-links">
                <Button
                    variant="text"
                    type="button"
                    onClick={onNavigateToLogin}
                >
                    {loginLinkLabel}
                </Button>
            </div>
        </AuthPageShell>
    );
};
