/**
 * @module LoginConstants
 * @description Константы и статическая конфигурация страницы входа.
 */

import type {
    LoginFieldDefinition,
    LoginPageContent,
} from '../types/login';

/** Текстовый контент страницы входа. */
export const LOGIN_PAGE_CONTENT: LoginPageContent = {
    title: 'Вход в систему',
    submitLabel: 'Войти',
    documentTitle: 'Вход - FlexiKanban',
    forgotPasswordLink: {
        label: 'Забыли пароль?',
        path: '/forgot-password',
    },
    registerLink: {
        label: 'Регистрация',
        path: '/register',
    },
};

/** Конфигурация полей формы входа. */
export const LOGIN_FIELD_DEFINITIONS: LoginFieldDefinition[] = [
    {
        name: 'email',
        label: 'Email',
        type: 'email',
        required: true,
    },
    {
        name: 'password',
        label: 'Пароль',
        type: 'password',
        required: true,
    },
];
