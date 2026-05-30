/**
 * @module TypesProjectInvitation
 * @description Типы страницы приглашения в проект.
 */

/** Состояние экрана подтверждения приглашения в проект. */
export type ProjectInvitationStatus = 'loading' | 'no-token' | 'auth-required' | 'error';

/** Статический контент страницы приглашения в проект. */
export interface ProjectInvitationPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Подзаголовок-бейдж над заголовком. */
    eyebrowLabel: string;
    /** Описание сценария подтверждения приглашения. */
    description: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Текст состояния загрузки. */
    loadingMessage: string;
    /** Дополнительная подпись для состояния загрузки. */
    loadingNote: string;
    /** Текст сценария, когда требуется вход в аккаунт. */
    authRequiredMessage: string;
    /** Подпись основной кнопки в сценарии входа. */
    authRequiredPrimaryActionLabel: string;
    /** Подпись вторичной кнопки в сценарии входа. */
    authRequiredSecondaryActionLabel: string;
    /** Подпись fallback-кнопки для неавторизованного пользователя. */
    fallbackLoginActionLabel: string;
    /** Подпись fallback-кнопки для авторизованного пользователя. */
    fallbackProjectsActionLabel: string;
    /** Текст состояния без токена. */
    noTokenMessage: string;
    /** Базовый текст ошибки подтверждения приглашения. */
    genericErrorMessage: string;
}

/** Пропсы view страницы приглашения в проект. */
export interface ProjectInvitationViewProps {
    /** Заголовок страницы. */
    title: string;
    /** Подзаголовок-бейдж над заголовком. */
    eyebrowLabel: string;
    /** Описание сценария подтверждения приглашения. */
    description: string;
    /** Текущее состояние экрана приглашения. */
    status: ProjectInvitationStatus;
    /** Текст состояния загрузки. */
    loadingMessage: string;
    /** Дополнительная подпись для состояния загрузки. */
    loadingNote: string;
    /** Текст сценария, когда требуется вход в аккаунт. */
    authRequiredMessage: string;
    /** Подпись основной кнопки в сценарии входа. */
    authRequiredPrimaryActionLabel: string;
    /** Подпись вторичной кнопки в сценарии входа. */
    authRequiredSecondaryActionLabel: string;
    /** Текст ошибки подтверждения приглашения. */
    errorMessage: string;
    /** Текст состояния без токена. */
    noTokenMessage: string;
    /** Подпись fallback-кнопки для текущего сценария. */
    fallbackActionLabel: string;
    /** Переход на обычную страницу входа. */
    onNavigateToLogin: () => void;
    /** Переход на страницу входа с возвратом к приглашению. */
    onNavigateToInvitationLogin: () => void;
    /** Выполнение fallback-действия для текущего состояния. */
    onFallbackAction: () => void;
}
