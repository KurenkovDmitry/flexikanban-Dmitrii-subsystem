/**
 * @module ProfileConstants
 * @description Статический контент страницы профиля.
 */

/** Тексты и подписи страницы профиля. */
export const PROFILE_PAGE_TEXT = {
    documentTitle: 'Настройки аккаунта - FlexiKanban',
    title: 'Настройки аккаунта',
    tabs: {
        profile: 'Профиль',
        settings: 'Настройки',
        sessions: 'Сессии',
    },
    lockedAccountLabel: 'Аккаунт заблокирован',
    selectedAvatarLabel: 'Новое фото выбрано',
    clearSelectedAvatarLabel: 'Отменить',
    removeAvatarLabel: 'Удалить текущий аватар',
    uploadAvatarLabel: 'Загрузить Фото',
    changeAvatarLabel: 'Сменить',
    securitySettingsTitle: 'Настройки безопасности и конфиденциальности',
    safeModeTitle: 'Безопасный режим',
    safeModeDescription: 'Цензура небезопасного контента',
    newsletterTitle: 'Рассылка новостей',
    newsletterDescription: 'Получать письма об обновлениях и новых функциях',
    technicalNewsletterTitle: 'Технические уведомления',
    technicalNewsletterDescription: 'Получать технически важные письма сервиса и уведомления о закрытии задач',
    newPasswordLabel: 'Введите новый пароль',
    confirmNewPasswordLabel: 'Повторите новый пароль',
    submitIdleLabel: 'Сохранить изменения',
    submitLoadingLabel: 'Сохранение...',
    submitErrorMessage: 'Ошибка при обновлении профиля',
    profileUpdatedToast: 'Профиль успешно обновлен',
    passwordUpdatedToast: 'Пароль успешно обновлен',
    appearanceTitle: 'Внешний вид',
    optimizedBackgroundTitle: 'Оптимизированный фон',
    optimizedBackgroundDescription:
        'Заменяет анимированный фон на статичный градиент для повышения производительности',
    sessionsTitle: 'Активные сессии',
    sessionsEmptyLabel: 'Нет активных сессий',
    currentSessionLabel: 'Текущая',
    unknownDeviceLabel: 'Неизвестное устройство',
    lastActivityPrefix: 'Последняя активность:',
} as const;
