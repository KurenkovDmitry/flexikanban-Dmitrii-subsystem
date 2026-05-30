/**
 * @module TypesLogin
 * @description Набор типов и интерфейсов соответствующей части приложения.
 */

import type { FormEvent } from 'react';

/**
 * Возможные имена полей формы входа.
 */
export type LoginFieldName = 'email' | 'password';

/**
 * Интерфейс LoginFormErrors.
 */
export interface LoginFormErrors {
    /** Email, связанный с сущностью. */
    email?: string;
    /** Пароль или его новое значение. */
    password?: string;
    /** Значение поля `general`. */
    general?: string;
}

/**
 * Базовая конфигурация одного поля формы входа.
 */
export interface LoginFieldDefinition {
    /** Имя поля формы. */
    name: LoginFieldName;
    /** Подпись поля. */
    label: string;
    /** Тип HTML-поля. */
    type: 'email' | 'password';
    /** Требуется ли заполнение поля. */
    required: boolean;
}

/**
 * View-model одного поля формы входа.
 */
export interface LoginFieldViewModel extends LoginFieldDefinition {
    /** Текущее значение поля. */
    value: string;
    /** Ошибка, привязанная к полю. */
    error?: string;
    /** Обработчик изменения значения поля. */
    onChange: (value: string) => void;
}

/**
 * Конфигурация навигационной ссылки auth-страницы.
 */
export interface LoginLinkConfig {
    /** Текст ссылки. */
    label: string;
    /** Маршрут перехода. */
    path: string;
}

/**
 * Текстовая конфигурация страницы входа.
 */
export interface LoginPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Текст основной кнопки. */
    submitLabel: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Ссылка на восстановление пароля. */
    forgotPasswordLink: LoginLinkConfig;
    /** Ссылка на регистрацию. */
    registerLink: LoginLinkConfig;
}

/**
 * Интерфейс LoginViewProps.
 */
export interface LoginViewProps {
    /** Заголовок формы. */
    title: string;
    /** Список полей формы. */
    fields: LoginFieldViewModel[];
    /** Общая ошибка формы. */
    generalError?: string;
    /** Флаг выполняющейся загрузки. */
    loading: boolean;
    /** Значение поля `handleSubmit`. */
    handleSubmit: (e: FormEvent<HTMLFormElement>) => void;
    /** Текст основной кнопки. */
    submitLabel: string;
    /** Текст ссылки восстановления пароля. */
    forgotPasswordLabel: string;
    /** Текст ссылки регистрации. */
    registerLabel: string;
    /** Переход к восстановлению пароля. */
    onNavigateToForgotPassword: () => void;
    /** Переход к регистрации. */
    onNavigateToRegister: () => void;
}
