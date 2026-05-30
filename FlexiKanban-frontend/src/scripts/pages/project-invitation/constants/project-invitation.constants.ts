/**
 * @module ProjectInvitationConstants
 * @description Статический контент и сообщения страницы приглашения в проект.
 */

import type { ProjectInvitationPageContent } from '../types/project-invitation';

/** Текстовый контент страницы приглашения в проект. */
export const PROJECT_INVITATION_PAGE_CONTENT: ProjectInvitationPageContent = {
    title: 'Приглашение в проект',
    eyebrowLabel: 'Доступ по приглашению',
    description: 'Подтвердите приглашение, чтобы получить доступ к нужному проекту в FlexiKanban.',
    documentTitle: 'Приглашение в проект - FlexiKanban',
    loadingMessage: 'Проверяем приглашение и доступ к проекту...',
    loadingNote: 'Обычно это занимает всего пару секунд.',
    authRequiredMessage: 'Чтобы принять приглашение, сначала войдите в аккаунт приглашенного пользователя.',
    authRequiredPrimaryActionLabel: 'Войти и продолжить',
    authRequiredSecondaryActionLabel: 'Открыть обычный вход',
    fallbackLoginActionLabel: 'Перейти ко входу',
    fallbackProjectsActionLabel: 'Перейти к проектам',
    noTokenMessage: 'В ссылке приглашения отсутствует токен. Откройте полную ссылку из письма или попросите отправить новое приглашение.',
    genericErrorMessage: 'Не удалось подтвердить приглашение. Ссылка могла устареть или уже быть использована.',
};

/** Сообщения об ошибках подтверждения приглашения. */
export const PROJECT_INVITATION_ERROR_MESSAGES = {
    unauthorized: 'Нужно войти в аккаунт приглашенного пользователя.',
    forbidden: 'Это приглашение предназначено для другого пользователя. Войдите под приглашенным аккаунтом.',
    notFound: 'Приглашение не найдено или проект уже недоступен.',
    alreadyConfirmed: 'Это приглашение уже было подтверждено.',
    fallback: 'Не удалось подтвердить приглашение.',
} as const;
