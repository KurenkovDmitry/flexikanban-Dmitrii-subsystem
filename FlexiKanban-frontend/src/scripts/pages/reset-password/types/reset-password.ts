/**
 * @module ResetPasswordTypes
 * @description Типы страницы сброса пароля.
 */

import type { FormEvent } from 'react';

/** Статический контент страницы сброса пароля. */
export interface ResetPasswordPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Подпись поля нового пароля. */
    passwordLabel: string;
    /** Подпись поля подтверждения пароля. */
    confirmPasswordLabel: string;
    /** Текст основной кнопки формы. */
    submitLabel: string;
    /** Сообщение об успешном сбросе пароля. */
    successMessage: string;
    /** Подпись кнопки после успешного сброса. */
    successActionLabel: string;
    /** Подпись fallback-кнопки возврата ко входу. */
    fallbackActionLabel: string;
    /** Сообщение об отсутствии токена. */
    tokenMissingMessage: string;
    /** Сообщение об ошибке отправки нового пароля. */
    submitErrorMessage: string;
    /** Сообщение о несовпадении паролей. */
    passwordsMismatchMessage: string;
}

/** Пропсы view страницы сброса пароля. */
export interface ResetPasswordViewProps {
    /** Заголовок страницы. */
    title: string;
    /** Текущее значение нового пароля. */
    password: string;
    /** Текущее значение подтверждения пароля. */
    confirmPassword: string;
    /** Флаг отправки формы. */
    isLoading: boolean;
    /** Флаг успешного сброса пароля. */
    isSuccess: boolean;
    /** Общая ошибка формы. */
    generalError?: string;
    /** Флаг отсутствия токена сброса. */
    tokenMissing: boolean;
    /** Подпись поля нового пароля. */
    passwordLabel: string;
    /** Подпись поля подтверждения пароля. */
    confirmPasswordLabel: string;
    /** Текст основной кнопки формы. */
    submitLabel: string;
    /** Сообщение об успешном сбросе пароля. */
    successMessage: string;
    /** Подпись кнопки после успешного сброса. */
    successActionLabel: string;
    /** Подпись fallback-кнопки возврата ко входу. */
    fallbackActionLabel: string;
    /** Сообщение об отсутствии токена. */
    tokenMissingMessage: string;
    /** Обработчик изменения нового пароля. */
    onPasswordChange: (value: string) => void;
    /** Обработчик изменения подтверждения пароля. */
    onConfirmPasswordChange: (value: string) => void;
    /** Обработчик отправки формы. */
    handleSubmit: (event: FormEvent<HTMLFormElement>) => void;
    /** Переход к странице входа. */
    onNavigateToLogin: () => void;
}
