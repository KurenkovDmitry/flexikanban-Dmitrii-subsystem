/**
 * @module ForgotPasswordConstants
 * @description Статический контент и конфигурация страницы восстановления пароля.
 */

import type { ForgotPasswordPageContent } from '../types/forgot-password';

/** Текстовый контент страницы восстановления пароля. */
export const FORGOT_PASSWORD_PAGE_CONTENT: ForgotPasswordPageContent = {
    title: 'Восстановление пароля',
    description: 'Введите email, связанный с вашим аккаунтом - мы отправим ссылку для сброса пароля.',
    submitLabel: 'Отправить ссылку',
    backToLoginLabel: 'Вернуться ко входу',
    documentTitle: 'Восстановление пароля - FlexiKanban',
    submitErrorMessage: 'Не удалось отправить письмо. Проверьте email или попробуйте позже.',
    successMessagePrefix: 'Письмо со ссылкой для сброса пароля отправлено на',
    successMessageSuffix: 'Проверьте почту.',
};
