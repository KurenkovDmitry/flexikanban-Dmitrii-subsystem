/**
 * @module ViewsLogin
 * @description Компонент представления и UI-структура соответствующей части приложения.
 */

import type { LoginFieldViewModel, LoginViewProps } from '../types/login';

import { AuthPageShell } from '../../../components/auth/views/auth-page-shell';
import { InputField } from '../../../components/input-field/views/input-field';
import { Button } from '../../../components/button/views/button';

/**
 * Компонент LoginView.
 * @param {LoginViewProps} props - Данные и обработчики формы входа
 * @returns {JSX.Element} Разметка страницы входа
 */
export const LoginView = ({
    title,
    fields,
    generalError,
    loading,
    handleSubmit,
    submitLabel,
    forgotPasswordLabel,
    registerLabel,
    onNavigateToForgotPassword,
    onNavigateToRegister,
}: LoginViewProps) => {
    return (
        <AuthPageShell title={title} onSubmit={handleSubmit}>
            {fields.map((field: LoginFieldViewModel) => (
                <InputField
                    key={field.name}
                    type={field.type}
                    label={field.label}
                    value={field.value}
                    onChange={(e) => field.onChange(e.target.value)}
                    error={field.error}
                    required={field.required}
                />
            ))}
            {generalError && <div className="error-message">{generalError}</div>}

            <Button loading={loading} type="submit" fullWidth>{submitLabel}</Button>

            <div className="auth-links">
                <Button
                    variant="text"
                    type="button"
                    onClick={onNavigateToForgotPassword}
                >
                    {forgotPasswordLabel}
                </Button>
                <Button
                    variant="text"
                    type="button"
                    onClick={onNavigateToRegister}
                >
                    {registerLabel}
                </Button>
            </div>
        </AuthPageShell>
    );
};
