/**
 * @module TypesRegister
 * @description Набор типов и интерфейсов соответствующей части приложения.
 */

import type { FormEvent } from 'react';

/**
 * Допустимые имена полей формы регистрации.
 */
export type RegisterFieldName = 'name' | 'email' | 'password' | 'confirmPassword';

/**
 * Интерфейс RegisterFormErrors.
 */
export interface RegisterFormErrors {
    /** Человекочитаемое имя сущности. */
    name?: string;
    /** Email, связанный с сущностью. */
    email?: string;
    /** Пароль или его новое значение. */
    password?: string;
    /** Значение поля `confirmPassword`. */
    confirmPassword?: string;
    /** Значение поля `general`. */
    general?: string;
}

/**
 * Базовая конфигурация поля регистрации.
 */
export interface RegisterFieldDefinition {
    /** Имя поля формы. */
    name: RegisterFieldName;
    /** Человекочитаемая подпись. */
    label: string;
    /** Тип HTML-поля. */
    type: 'text' | 'email' | 'password';
    /** Значение поля `required`. */
    required: boolean;
}

/**
 * View-model поля регистрации для передачи во view.
 */
export interface RegisterFieldViewModel extends RegisterFieldDefinition {
    /** Текущее значение поля. */
    value: string;
    /** Текст ошибки текущего поля. */
    error?: string;
    /** Обработчик изменения значения поля. */
    onChange: (value: string) => void;
    /** Валидация поля по blur. */
    onBlurValidate: (value: string) => string;
}

/**
 * Конфигурация ссылки, используемой на странице регистрации.
 */
export interface RegisterLinkConfig {
    /** Текст ссылки. */
    label: string;
    /** Целевой маршрут. */
    path: string;
}

/**
 * Текстовый блок юридического согласия на странице регистрации.
 */
export interface RegisterConsentContent {
    /** Префикс перед пользовательским соглашением. */
    prefix: string;
    /** Связующий текст между документами. */
    between: string;
    /** Ссылка на пользовательское соглашение. */
    agreement: RegisterLinkConfig;
    /** Ссылка на политику обработки данных. */
    policy: RegisterLinkConfig;
}

/**
 * Статический контент страницы регистрации.
 */
export interface RegisterPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Текст основной кнопки. */
    submitLabel: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Ссылка на страницу входа. */
    loginLink: RegisterLinkConfig;
    /** Юридическое согласие. */
    consent: RegisterConsentContent;
}

/**
 * Интерфейс RegisterViewProps.
 */
export interface RegisterViewProps {
    /** Заголовок формы. */
    title: string;
    /** Набор полей формы. */
    fields: RegisterFieldViewModel[];
    /** Общая ошибка формы. */
    generalError?: string;
    /** Флаг выполняющейся загрузки. */
    loading: boolean;
    /** Значение поля `handleSubmit`. */
    handleSubmit: (e: FormEvent<HTMLFormElement>) => void;
    /** Текст основной кнопки. */
    submitLabel: string;
    /** Текст ссылки на вход. */
    loginLinkLabel: string;
    /** Обработчик перехода к входу. */
    onNavigateToLogin: () => void;
    /** Текстовый блок юридического согласия. */
    consent: RegisterConsentContent;
}
