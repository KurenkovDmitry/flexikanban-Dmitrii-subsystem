/**
 * @module HooksUseregister
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';

import { authApi } from '../../../api/auth';
import { extractAuthFormError } from '../../../utils/authFormError';
import { validateEmail, validatePassword } from '../../../utils/authValidation';
import { REGISTER_FIELD_DEFINITIONS, REGISTER_PAGE_CONTENT } from '../constants/register.constants';
import type {
    RegisterFieldDefinition,
    RegisterFieldName,
    RegisterFieldViewModel,
    RegisterFormErrors,
    RegisterViewProps,
} from '../types/register';

/** Валидирует имя по тем же правилам, что и backend. */
const validateName = (name: string): string => {
    if (!name.trim()) return 'Имя не может быть пустым';
    if (name.length < 2 || name.length > 50) return 'Имя должно быть от 2 до 50 символов';
    if (!/^[a-zA-Zа-яА-ЯёЁ0-9_\-\s]+$/.test(name)) {
        return 'Имя содержит недопустимые символы';
    }
    return '';
};

/**
 * Очищает серверные и общие ошибки для редактируемого поля.
 * @param currentErrors - Текущее состояние ошибок
 * @param field - Поле, которое пользователь меняет
 * @returns Обновлённое состояние ошибок
 */
const clearRegisterFieldErrors = (
    currentErrors: RegisterFormErrors,
    field: RegisterFieldName,
): RegisterFormErrors => {
    const nextErrors = { ...currentErrors };
    let hasChanges = false;

    if (nextErrors[field]) {
        delete nextErrors[field];
        hasChanges = true;
    }

    if (nextErrors.general) {
        delete nextErrors.general;
        hasChanges = true;
    }

    if (field === 'password' && nextErrors.confirmPassword) {
        delete nextErrors.confirmPassword;
        hasChanges = true;
    }

    return hasChanges ? nextErrors : currentErrors;
};

/**
 * Раскладывает сообщения backend по полям формы, если это возможно.
 * @param message - Сообщение, пришедшее с сервера
 * @returns Объект ошибок формы
 */
const mapRegisterErrorToFormErrors = (message: string): RegisterFormErrors => {
    if (message.startsWith('Имя ')) {
        return { name: message };
    }

    if (message === 'Неверный email' || message.startsWith('Email ')) {
        return { email: message };
    }

    if (message.startsWith('Пароль ')) {
        return { password: message };
    }

    return { general: message };
};

/** Presenter-хук страницы регистрации. Управляет формой, валидацией каждого поля и вызовом API. */
export const useRegisterPresenter = (): RegisterViewProps => {
    const navigate = useNavigate();
    const [name, setName] = useState('');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [confirmPassword, setConfirmPassword] = useState('');
    const [errors, setErrors] = useState<RegisterFormErrors>({});
    const [loading, setLoading] = useState(false);

    useEffect(() => {
        document.title = REGISTER_PAGE_CONTENT.documentTitle;
    }, []);

    const handleNameChange = (value: string) => {
        setName(value);
        setErrors((currentErrors) => clearRegisterFieldErrors(currentErrors, 'name'));
    };

    const handleEmailChange = (value: string) => {
        setEmail(value);
        setErrors((currentErrors) => clearRegisterFieldErrors(currentErrors, 'email'));
    };

    const handlePasswordChange = (value: string) => {
        setPassword(value);
        setErrors((currentErrors) => clearRegisterFieldErrors(currentErrors, 'password'));
    };

    const handleConfirmPasswordChange = (value: string) => {
        setConfirmPassword(value);
        setErrors((currentErrors) => clearRegisterFieldErrors(currentErrors, 'confirmPassword'));
    };

    const validateSingleField = (field: RegisterFieldName, value: string): string => {
        switch (field) {
            case 'name':
                return validateName(value);
            case 'email':
                return validateEmail(value);
            case 'password':
                return validatePassword(value);
            case 'confirmPassword':
                return value === password ? '' : 'Пароли не совпадают';
            default:
                return '';
        }
    };

    const validateForm = () => {
        const newErrors: RegisterFormErrors = {
            name: validateSingleField('name', name),
            email: validateSingleField('email', email),
            password: validateSingleField('password', password),
            confirmPassword: validateSingleField('confirmPassword', confirmPassword),
        };

        const filteredErrors: RegisterFormErrors = {};
        (Object.entries(newErrors) as [keyof RegisterFormErrors, string | undefined][]).forEach(([key, value]) => {
            if (value) {
                filteredErrors[key] = value;
            }
        });
        return filteredErrors;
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
            await authApi.register({ name, email, password });
            navigate('/login', { state: { message: 'Регистрация успешна! Теперь вы можете войти.' } });
        } catch (error: unknown) {
            const normalizedError = extractAuthFormError(error, 'Ошибка регистрации');
            setErrors(mapRegisterErrorToFormErrors(normalizedError.message));
        } finally {
            setLoading(false);
        }
    };

    const handleNavigateToLogin = () => {
        navigate(REGISTER_PAGE_CONTENT.loginLink.path);
    };

    const fieldValues: Record<RegisterFieldName, string> = {
        name,
        email,
        password,
        confirmPassword,
    };

    const fieldHandlers: Record<RegisterFieldName, (value: string) => void> = {
        name: handleNameChange,
        email: handleEmailChange,
        password: handlePasswordChange,
        confirmPassword: handleConfirmPasswordChange,
    };

    const fields: RegisterFieldViewModel[] = REGISTER_FIELD_DEFINITIONS.map((field: RegisterFieldDefinition) => ({
        ...field,
        value: fieldValues[field.name],
        error: errors[field.name],
        onChange: fieldHandlers[field.name],
        onBlurValidate: (value: string) => validateSingleField(field.name, value),
    }));

    return {
        title: REGISTER_PAGE_CONTENT.title,
        fields,
        generalError: errors.general,
        loading,
        handleSubmit,
        submitLabel: REGISTER_PAGE_CONTENT.submitLabel,
        loginLinkLabel: REGISTER_PAGE_CONTENT.loginLink.label,
        onNavigateToLogin: handleNavigateToLogin,
        consent: REGISTER_PAGE_CONTENT.consent,
    };
};
