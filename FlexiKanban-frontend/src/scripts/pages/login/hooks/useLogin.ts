/**
 * @module HooksUselogin
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';

import { authApi } from '../../../api/auth';
import { useAuth } from '../../../context/useAuth';
import { useLocationFlashToast } from '../../../hooks/useLocationFlashToast';
import { extractAuthFormError } from '../../../utils/authFormError';
import { validateEmail } from '../../../utils/authValidation';
import { LOGIN_FIELD_DEFINITIONS, LOGIN_PAGE_CONTENT } from '../constants/login.constants';
import type {
    LoginFieldDefinition,
    LoginFieldName,
    LoginFieldViewModel,
    LoginFormErrors,
    LoginViewProps,
} from '../types/login';

/** Не позволяет отправлять форму входа с пустым паролем. */
const validatePassword = (password: string): string => {
    return password.trim() ? '' : 'Введите пароль';
};

/**
 * Очищает локальные ошибки формы для изменённого поля и общего сообщения.
 * @param currentErrors - Текущее состояние ошибок
 * @param field - Поле, которое изменил пользователь
 * @returns Обновлённое состояние ошибок
 */
const clearLoginFieldErrors = (
    currentErrors: LoginFormErrors,
    field: LoginFieldName,
): LoginFormErrors => {
    if (!currentErrors[field] && !currentErrors.general) {
        return currentErrors;
    }

    const nextErrors = { ...currentErrors };
    delete nextErrors[field];
    delete nextErrors.general;

    return nextErrors;
};

/**
 * Форматирует время ожидания throttling в читаемый для пользователя вид.
 * @param retryAfterSeconds - Количество секунд до следующей попытки
 * @returns Строка с длительностью ожидания
 */
const formatRetryAfter = (retryAfterSeconds: number): string => {
    if (retryAfterSeconds < 60) {
        return `${retryAfterSeconds} сек.`;
    }

    const minutes = Math.floor(retryAfterSeconds / 60);
    const seconds = retryAfterSeconds % 60;

    if (retryAfterSeconds < 3600) {
        return seconds > 0 ? `${minutes} мин. ${seconds} сек.` : `${minutes} мин.`;
    }

    const hours = Math.floor(minutes / 60);
    const remainingMinutes = minutes % 60;

    return remainingMinutes > 0 ? `${hours} ч. ${remainingMinutes} мин.` : `${hours} ч.`;
};

/**
 * Добавляет к сообщению сервера пояснение о времени ожидания при throttling.
 * @param message - Исходное сообщение сервера
 * @param retryAfterSeconds - Время ожидания в секундах
 * @returns Сообщение для отображения на форме
 */
const buildLoginErrorMessage = (message: string, retryAfterSeconds?: number): string => {
    if (!retryAfterSeconds) {
        return message;
    }

    return `${message} Попробуйте снова через ${formatRetryAfter(retryAfterSeconds)}.`;
};

/**
 * Presenter-хук страницы входа.
 * Управляет формой, валидацией, вызовом API и обновлением AuthContext после успешного входа.
 */
export function useLoginPresenter(): LoginViewProps {
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [errors, setErrors] = useState<LoginFormErrors>({});
    const [loading, setLoading] = useState(false);
    const navigate = useNavigate();
    const location = useLocation();

    useLocationFlashToast('success');

    useEffect(() => {
        document.title = LOGIN_PAGE_CONTENT.documentTitle;
    }, []);

    const validateForm = () => {
        const newErrors: LoginFormErrors = {};
        const emailError = validateEmail(email);
        const passwordError = validatePassword(password);

        if (emailError) newErrors.email = emailError;
        if (passwordError) newErrors.password = passwordError;

        return newErrors;
    };

    const { login: authLogin } = useAuth();

    const handleEmailChange = (value: string) => {
        setEmail(value);
        setErrors((currentErrors) => clearLoginFieldErrors(currentErrors, 'email'));
    };

    const handlePasswordChange = (value: string) => {
        setPassword(value);
        setErrors((currentErrors) => clearLoginFieldErrors(currentErrors, 'password'));
    };

    const handleSubmit = async (e: FormEvent<HTMLFormElement>) => {
        e.preventDefault();
        const formErrors = validateForm();
        if (Object.keys(formErrors).length > 0) {
            setErrors(formErrors);
            return;
        }

        setLoading(true);
        setErrors({});
        try {
            const result = await authApi.login(email, password);
            const accessToken = result.accessToken || result.token || '';

            if (!accessToken) {
                throw new Error('Токен не получен');
            }

            localStorage.setItem('access_token', accessToken);

            const user = await authApi.getMe();

            authLogin(accessToken, user);

            const redirectTo = typeof location.state?.redirectTo === 'string'
                ? location.state.redirectTo
                : null;

            if (redirectTo) {
                const redirectState = location.state?.redirectState;
                navigate(redirectTo, redirectState ? { replace: true, state: redirectState } : { replace: true });
            } else {
                navigate('/projects', { state: { message: 'Вы успешно вошли в систему!' } });
            }
        } catch (error: unknown) {
            localStorage.removeItem('access_token');
            const normalizedError = extractAuthFormError(error, 'Ошибка авторизации');

            setErrors({
                general: buildLoginErrorMessage(
                    normalizedError.message,
                    normalizedError.retryAfterSeconds,
                ),
            });
        } finally {
            setLoading(false);
        }
    };

    const handleNavigateToForgotPassword = () => {
        navigate(LOGIN_PAGE_CONTENT.forgotPasswordLink.path);
    };

    const handleNavigateToRegister = () => {
        navigate(LOGIN_PAGE_CONTENT.registerLink.path);
    };

    const fieldValues: Record<LoginFieldName, string> = {
        email,
        password,
    };

    const fieldErrors: LoginFormErrors = {
        email: errors.email,
        password: errors.password,
    };

    const fieldHandlers: Record<LoginFieldName, (value: string) => void> = {
        email: handleEmailChange,
        password: handlePasswordChange,
    };

    const fields: LoginFieldViewModel[] = LOGIN_FIELD_DEFINITIONS.map((field: LoginFieldDefinition) => ({
        ...field,
        value: fieldValues[field.name],
        error: fieldErrors[field.name],
        onChange: fieldHandlers[field.name],
    }));

    return {
        title: LOGIN_PAGE_CONTENT.title,
        fields,
        generalError: errors.general,
        loading,
        handleSubmit,
        submitLabel: LOGIN_PAGE_CONTENT.submitLabel,
        forgotPasswordLabel: LOGIN_PAGE_CONTENT.forgotPasswordLink.label,
        registerLabel: LOGIN_PAGE_CONTENT.registerLink.label,
        onNavigateToForgotPassword: handleNavigateToForgotPassword,
        onNavigateToRegister: handleNavigateToRegister,
    };
}
