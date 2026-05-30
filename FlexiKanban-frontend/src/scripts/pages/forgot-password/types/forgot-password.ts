/**
 * @module ForgotPasswordTypes
 * @description Типы страницы восстановления пароля.
 */

import type { FormEvent } from 'react';

/** Статический контент страницы восстановления пароля. */
export interface ForgotPasswordPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Описание сценария восстановления пароля. */
    description: string;
    /** Текст основной кнопки формы. */
    submitLabel: string;
    /** Текст кнопки возврата к форме входа. */
    backToLoginLabel: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Сообщение по умолчанию при ошибке отправки письма. */
    submitErrorMessage: string;
    /** Начало успешного сообщения о доставке письма. */
    successMessagePrefix: string;
    /** Завершение успешного сообщения о доставке письма. */
    successMessageSuffix: string;
}

/** Пропсы view страницы восстановления пароля. */
export interface ForgotPasswordViewProps {
    /** Заголовок страницы. */
    title: string;
    /** Описание сценария восстановления пароля. */
    description: string;
    /** Текущее значение email. */
    email: string;
    /** Флаг отправки запроса на backend. */
    isLoading: boolean;
    /** Флаг успешной отправки письма. */
    isSubmitted: boolean;
    /** Общая ошибка формы. */
    generalError?: string;
    /** Текст основной кнопки формы. */
    submitLabel: string;
    /** Текст кнопки возврата ко входу. */
    backToLoginLabel: string;
    /** Начало успешного сообщения о доставке письма. */
    successMessagePrefix: string;
    /** Завершение успешного сообщения о доставке письма. */
    successMessageSuffix: string;
    /** Обработчик изменения email. */
    onEmailChange: (value: string) => void;
    /** Обработчик отправки формы. */
    handleSubmit: (event: FormEvent<HTMLFormElement>) => void;
    /** Переход к странице входа. */
    onNavigateToLogin: () => void;
}
