/**
 * @module EmailConfirmationTypes
 * @description Типы страницы подтверждения email.
 */

/** Возможные состояния подтверждения email. */
export type ConfirmationStatus = 'loading' | 'success' | 'error' | 'no-token';

/** Статический контент страницы подтверждения email. */
export interface EmailConfirmationPageContent {
    /** Заголовок страницы. */
    title: string;
    /** Заголовок вкладки браузера. */
    documentTitle: string;
    /** Текст состояния загрузки. */
    loadingMessage: string;
    /** Текст успешного подтверждения email. */
    successMessage: string;
    /** Текст ошибки подтверждения email. */
    errorMessage: string;
    /** Текст состояния без токена подтверждения. */
    noTokenMessage: string;
    /** Подпись кнопки после успешного подтверждения. */
    successActionLabel: string;
    /** Подпись кнопки для fallback-сценариев. */
    fallbackActionLabel: string;
}

/** Пропсы view страницы подтверждения email. */
export interface EmailConfirmationViewProps {
    /** Заголовок страницы. */
    title: string;
    /** Текущее состояние подтверждения email. */
    status: ConfirmationStatus;
    /** Текст состояния загрузки. */
    loadingMessage: string;
    /** Текст успешного подтверждения email. */
    successMessage: string;
    /** Текст ошибки подтверждения email. */
    errorMessage: string;
    /** Текст состояния без токена подтверждения. */
    noTokenMessage: string;
    /** Подпись кнопки после успешного подтверждения. */
    successActionLabel: string;
    /** Подпись кнопки для fallback-сценариев. */
    fallbackActionLabel: string;
    /** Переход к странице входа. */
    onNavigateToLogin: () => void;
}
