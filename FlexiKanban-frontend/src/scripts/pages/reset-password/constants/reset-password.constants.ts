/**
 * @module ResetPasswordConstants
 * @description Статический контент страницы сброса пароля.
 */

import type { ResetPasswordPageContent } from '../types/reset-password';

/** Текстовый контент страницы сброса пароля. */
export const RESET_PASSWORD_PAGE_CONTENT: ResetPasswordPageContent = {
    title: 'Новый пароль',
    documentTitle: 'Сброс пароля - FlexiKanban',
    passwordLabel: 'Новый пароль',
    confirmPasswordLabel: 'Подтвердите пароль',
    submitLabel: 'Сохранить пароль',
    successMessage: 'Пароль успешно изменён. Теперь вы можете войти с новым паролем.',
    successActionLabel: 'Войти в аккаунт',
    fallbackActionLabel: 'Вернуться ко входу',
    tokenMissingMessage: 'Недействительная ссылка для сброса пароля. Запросите новую.',
    submitErrorMessage: 'Не удалось сбросить пароль. Ссылка могла устареть - запросите новую.',
    passwordsMismatchMessage: 'Пароли не совпадают',
};
