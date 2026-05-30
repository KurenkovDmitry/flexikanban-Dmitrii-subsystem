/**
 * @module EmailConfirmationConstants
 * @description Статический контент страницы подтверждения email.
 */

import type { EmailConfirmationPageContent } from '../types/email-confirmation';

/** Текстовый контент страницы подтверждения email. */
export const EMAIL_CONFIRMATION_PAGE_CONTENT: EmailConfirmationPageContent = {
    title: 'Подтверждение email',
    documentTitle: 'Подтверждение email - FlexiKanban',
    loadingMessage: 'Проверяем ссылку...',
    successMessage: 'Email успешно подтверждён! Теперь вы можете войти в систему.',
    errorMessage: 'Не удалось подтвердить email. Ссылка могла устареть или быть уже использована.',
    noTokenMessage: 'Ссылка для подтверждения не содержит токен. Проверьте письмо и перейдите по полной ссылке.',
    successActionLabel: 'Перейти ко входу',
    fallbackActionLabel: 'Вернуться ко входу',
};
