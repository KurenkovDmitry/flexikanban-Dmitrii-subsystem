/**
 * @module RegisterConstants
 * @description Константы и статическая конфигурация страницы регистрации.
 */

import type {
    RegisterFieldDefinition,
    RegisterPageContent,
} from '../types/register';

/** Текстовый контент страницы регистрации. */
export const REGISTER_PAGE_CONTENT: RegisterPageContent = {
    title: 'Регистрация',
    submitLabel: 'Зарегистрироваться',
    documentTitle: 'Регистрация - FlexiKanban',
    loginLink: {
        label: 'Уже есть аккаунт? Войти',
        path: '/login',
    },
    consent: {
        prefix: 'Подтверждая регистрацию, вы соглашаетесь с',
        between: 'и ознакомлены с',
        agreement: {
            label: 'Пользовательским соглашением',
            path: '/pdf/user_agreement.pdf',
        },
        policy: {
            label: 'Политикой об обработке персональных данных',
            path: '/pdf/personal_data_processing_policy.pdf',
        },
    },
};

/** Конфигурация полей формы регистрации. */
export const REGISTER_FIELD_DEFINITIONS: RegisterFieldDefinition[] = [
    {
        name: 'name',
        label: 'Имя',
        type: 'text',
        required: true,
    },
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
    {
        name: 'confirmPassword',
        label: 'Подтверждение пароля',
        type: 'password',
        required: true,
    },
];
