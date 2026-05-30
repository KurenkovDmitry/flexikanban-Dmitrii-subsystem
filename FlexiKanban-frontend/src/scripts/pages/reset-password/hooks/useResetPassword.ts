/**
 * @module HooksUseresetpassword
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';

import { authApi } from '../../../api/auth';
import { extractAuthFormError } from '../../../utils/authFormError';
import { validatePassword } from '../../../utils/authValidation';
import { RESET_PASSWORD_PAGE_CONTENT } from '../constants/reset-password.constants';
import type { ResetPasswordViewProps } from '../types/reset-password';

/**
 * Presenter-хук страницы сброса пароля.
 * Читает токен из URL-параметра `?token=`, валидирует поля и отправляет новый пароль.
 */
export const useResetPasswordPresenter = (): ResetPasswordViewProps => {
    const [password, setPassword] = useState('');
    const [confirmPassword, setConfirmPassword] = useState('');
    const [isLoading, setIsLoading] = useState(false);
    const [isSuccess, setIsSuccess] = useState(false);
    const [generalError, setGeneralError] = useState<string>();

    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const token = searchParams.get('token') ?? '';
    const tokenMissing = !token;

    useEffect(() => {
        document.title = RESET_PASSWORD_PAGE_CONTENT.documentTitle;
    }, []);

    const handlePasswordChange = (value: string) => {
        setPassword(value);

        if (generalError) {
            setGeneralError(undefined);
        }
    };

    const handleConfirmPasswordChange = (value: string) => {
        setConfirmPassword(value);

        if (generalError) {
            setGeneralError(undefined);
        }
    };

    const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        setGeneralError(undefined);

        if (tokenMissing) {
            return;
        }

        const passwordError = validatePassword(password);

        if (passwordError) {
            setGeneralError(passwordError);
            return;
        }

        if (password !== confirmPassword) {
            setGeneralError(RESET_PASSWORD_PAGE_CONTENT.passwordsMismatchMessage);
            return;
        }

        setIsLoading(true);
        try {
            await authApi.resetPassword({ token, password });
            setIsSuccess(true);
        } catch (error: unknown) {
            const normalizedError = extractAuthFormError(
                error,
                RESET_PASSWORD_PAGE_CONTENT.submitErrorMessage,
            );
            setGeneralError(normalizedError.message);
        } finally {
            setIsLoading(false);
        }
    };

    return {
        title: RESET_PASSWORD_PAGE_CONTENT.title,
        password,
        confirmPassword,
        isLoading,
        isSuccess,
        generalError,
        tokenMissing,
        passwordLabel: RESET_PASSWORD_PAGE_CONTENT.passwordLabel,
        confirmPasswordLabel: RESET_PASSWORD_PAGE_CONTENT.confirmPasswordLabel,
        submitLabel: RESET_PASSWORD_PAGE_CONTENT.submitLabel,
        successMessage: RESET_PASSWORD_PAGE_CONTENT.successMessage,
        successActionLabel: RESET_PASSWORD_PAGE_CONTENT.successActionLabel,
        fallbackActionLabel: RESET_PASSWORD_PAGE_CONTENT.fallbackActionLabel,
        tokenMissingMessage: RESET_PASSWORD_PAGE_CONTENT.tokenMissingMessage,
        onPasswordChange: handlePasswordChange,
        onConfirmPasswordChange: handleConfirmPasswordChange,
        handleSubmit,
        onNavigateToLogin: () => navigate('/login'),
    };
};
