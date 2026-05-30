/**
 * @module HooksUseforgotpassword
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';

import { authApi } from '../../../api/auth';
import { extractAuthFormError } from '../../../utils/authFormError';
import { validateEmail } from '../../../utils/authValidation';
import { FORGOT_PASSWORD_PAGE_CONTENT } from '../constants/forgot-password.constants';
import type { ForgotPasswordViewProps } from '../types/forgot-password';

/**
 * Presenter-хук страницы «Забыли пароль».
 * Управляет формой ввода email и запросом на отправку ссылки для сброса пароля.
 */
export const useForgotPasswordPresenter = (): ForgotPasswordViewProps => {
    const [email, setEmail] = useState('');
    const [isLoading, setIsLoading] = useState(false);
    const [isSubmitted, setIsSubmitted] = useState(false);
    const [generalError, setGeneralError] = useState<string>();
    const navigate = useNavigate();

    useEffect(() => {
        document.title = FORGOT_PASSWORD_PAGE_CONTENT.documentTitle;
    }, []);

    const handleEmailChange = (value: string) => {
        setEmail(value);

        if (generalError) {
            setGeneralError(undefined);
        }
    };

    const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        const normalizedEmail = email.trim();
        const emailError = validateEmail(normalizedEmail);

        setEmail(normalizedEmail);
        setGeneralError(undefined);

        if (emailError) {
            setGeneralError(emailError);
            return;
        }

        setIsLoading(true);
        try {
            await authApi.forgotPassword({ email: normalizedEmail });
            setIsSubmitted(true);
        } catch (error: unknown) {
            const normalizedError = extractAuthFormError(
                error,
                FORGOT_PASSWORD_PAGE_CONTENT.submitErrorMessage,
            );
            setGeneralError(normalizedError.message);
        } finally {
            setIsLoading(false);
        }
    };

    return {
        title: FORGOT_PASSWORD_PAGE_CONTENT.title,
        description: FORGOT_PASSWORD_PAGE_CONTENT.description,
        email,
        isLoading,
        isSubmitted,
        generalError,
        handleSubmit,
        submitLabel: FORGOT_PASSWORD_PAGE_CONTENT.submitLabel,
        backToLoginLabel: FORGOT_PASSWORD_PAGE_CONTENT.backToLoginLabel,
        successMessagePrefix: FORGOT_PASSWORD_PAGE_CONTENT.successMessagePrefix,
        successMessageSuffix: FORGOT_PASSWORD_PAGE_CONTENT.successMessageSuffix,
        onEmailChange: handleEmailChange,
        onNavigateToLogin: () => navigate('/login'),
    };
};
