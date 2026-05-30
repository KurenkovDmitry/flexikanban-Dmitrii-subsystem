/**
 * @module TypesProfile
 * @description Типы страницы профиля и локальных компонентов фичи.
 */

import type {
    ChangeEventHandler,
    Dispatch,
    FormEventHandler,
    SetStateAction,
} from 'react';
import type {
    NotificationDeliverySlot,
    NotificationScopePreference,
    NotificationScopeType,
} from '../../../types/notifications';

/** Идентификатор активной вкладки страницы профиля. */
export type ProfileTabId = 0 | 1 | 2;

/** Нормализованное состояние формы профиля. */
export interface ProfileFormData {
    /** Имя пользователя. */
    name: string;
    /** Email пользователя. */
    email: string;
    /** Новый пароль пользователя, если он хочет его изменить. */
    newPassword: string;
    /** Повтор нового пароля для локальной проверки совпадения. */
    confirmNewPassword: string;
    /** Текущий URL аватара пользователя. */
    avatarUrl: string;
    /** Включен ли безопасный режим. */
    safeMode: boolean;
    /** Подписан ли пользователь на маркетинговую рассылку. */
    marketingNewsletterSubscribed: boolean;
    /** Подписан ли пользователь на техническую (security/operational) рассылку. */
    technicalNewsletterSubscribed: boolean;
    /** Заблокирован ли аккаунт. */
    locked: boolean;
    /** Активен ли аккаунт. */
    enable: boolean;
}

/** Ошибки валидации полей формы профиля. */
export interface ProfileFieldErrors {
    /** Ошибка поля имени. */
    name?: string;
    /** Ошибка поля email. */
    email?: string;
    /** Ошибка поля нового пароля. */
    newPassword?: string;
    /** Ошибка поля повтора нового пароля. */
    confirmNewPassword?: string;
}

/** Готовая модель одной пользовательской сессии для отображения. */
export interface ProfileSessionViewModel {
    /** UUID сессии. */
    id: string;
    /** Отображаемая строка клиента. */
    clientLabel: string;
    /** Подпись с датой последней активности. */
    lastUsedLabel: string;
    /** Является ли сессия текущей. */
    isCurrent: boolean;
    /** Тип устройства для подбора иконки. */
    deviceType: 'desktop' | 'mobile';
}

/** Состояние формы глобальных настроек уведомлений. */
export interface ProfileNotificationGlobalForm {
    /** Включена ли email-доставка уведомлений. */
    emailEnabled: boolean;
    /** Timezone пользователя. */
    timezone: string;
    /** Идентификатор выбранного delivery slot. */
    deliverySlotId: string;
}

/** Состояние формы override-настройки уведомлений. */
export interface ProfileNotificationScopeForm {
    /** Тип сущности override. */
    scopeType: NotificationScopeType;
    /** Идентификатор сущности override. */
    scopeId: string;
    /** Включена ли email-доставка для сущности. */
    emailEnabled: boolean;
    /** Идентификатор выбранного delivery slot. */
    deliverySlotId: string;
}

/** Вариант объекта, к которому можно привязать индивидуальное правило уведомлений. */
export interface ProfileNotificationScopeOption {
    /** Идентификатор проекта, доски, колонки или задачи. */
    id: string;
    /** Тип объекта, совпадающий со scope_type notification-service. */
    scopeType: NotificationScopeType;
    /** Основное название объекта для селекта. */
    label: string;
    /** Подпись с родительской иерархией объекта. */
    description: string;
}

/** View-model настроек notification-service для вкладки профиля. */
export interface ProfileNotificationSettingsViewModel {
    /** Доступные серверные slots доставки. */
    slots: NotificationDeliverySlot[];
    /** Сохраненные override-настройки по сущностям. */
    scopePreferences: NotificationScopePreference[];
    /** Доступные объекты выбранного уровня для индивидуального правила. */
    scopeOptions: ProfileNotificationScopeOption[];
    /** Справочник загруженных объектов для подписей сохраненных правил. */
    scopeOptionLookup: Record<string, ProfileNotificationScopeOption>;
    /** Форма глобальных настроек. */
    globalForm: ProfileNotificationGlobalForm;
    /** Форма override-настройки. */
    scopeForm: ProfileNotificationScopeForm;
    /** Загружаются ли настройки. */
    isLoading: boolean;
    /** Сохраняются ли настройки. */
    isSaving: boolean;
    /** Загружаются ли объекты для селекта индивидуального правила. */
    scopeOptionsLoading: boolean;
    /** Изменяет email-флаг глобальных настроек. */
    onGlobalEmailChange: (value: boolean) => void;
    /** Изменяет timezone глобальных настроек. */
    onGlobalTimezoneChange: (value: string) => void;
    /** Изменяет выбранный delivery slot глобальных настроек. */
    onGlobalSlotChange: (value: string) => void;
    /** Сохраняет глобальные настройки. */
    onSaveGlobal: () => Promise<void>;
    /** Изменяет тип сущности override. */
    onScopeTypeChange: (value: NotificationScopeType) => void;
    /** Изменяет идентификатор сущности override. */
    onScopeIdChange: (value: string) => void;
    /** Изменяет email-флаг override. */
    onScopeEmailChange: (value: boolean) => void;
    /** Изменяет delivery slot override. */
    onScopeSlotChange: (value: string) => void;
    /** Сохраняет override-настройку. */
    onSaveScope: () => Promise<void>;
    /** Удаляет override-настройку. */
    onDeleteScope: (scopeType: NotificationScopeType, scopeId: string) => Promise<void>;
    /** Повторно загружает настройки. */
    onRefresh: () => Promise<void>;
}

/** Общие пропсы страницы профиля. */
export interface ProfileViewProps {
    /** Нормализованное состояние формы профиля. */
    formData: ProfileFormData;
    /** URL, который должен отображаться в основном аватаре. */
    displayAvatarUrl: string;
    /** Локальный preview URL выбранного файла аватара. */
    selectedAvatarPreviewUrl: string;
    /** Выбранный, но еще не сохраненный файл аватара. */
    avatarFile: File | null;
    /** Флаг сохранения профиля или удаления аватара. */
    isLoading: boolean;
    /** Ошибки полей формы профиля. */
    fieldErrors: ProfileFieldErrors;
    /** Активная вкладка страницы. */
    activeTab: ProfileTabId;
    /** Список активных сессий пользователя. */
    sessions: ProfileSessionViewModel[];
    /** Флаг загрузки списка сессий. */
    sessionsLoading: boolean;
    /** Идентификатор сессии, которая сейчас завершается. */
    terminatingSessionId: string | null;
    /** Включен ли оптимизированный фон. */
    optimizedBackground: boolean;
    /** Настройки уведомлений notification-service. */
    notificationSettings: ProfileNotificationSettingsViewModel;
    /** Обработчик изменения текстовых полей профиля. */
    onChange: ChangeEventHandler<HTMLInputElement | HTMLTextAreaElement>;
    /** Обработчик переключения булевых настроек профиля. */
    onToggle: (field: 'safeMode' | 'marketingNewsletterSubscribed' | 'technicalNewsletterSubscribed') => void;
    /** Обработчик выбора нового файла аватара. */
    onFileChange: ChangeEventHandler<HTMLInputElement>;
    /** Обработчик сброса локально выбранного файла аватара. */
    onClearSelectedAvatarFile: () => void;
    /** Обработчик отправки формы профиля. */
    onSubmit: FormEventHandler<HTMLFormElement>;
    /** Обработчик удаления текущего аватара. */
    onRemoveAvatar: () => Promise<void>;
    /** Обработчик смены вкладки страницы. */
    onTabChange: Dispatch<SetStateAction<ProfileTabId>>;
    /** Обработчик переключения оптимизированного фона. */
    onToggleOptimizedBackground: (value: boolean) => void;
    /** Обработчик завершения сессии по UUID. */
    onTerminateSession: (sessionId: string) => void;
}

/** Пропсы вкладки профиля с формой. */
export interface ProfileFormTabProps {
    /** Нормализованное состояние формы профиля. */
    formData: ProfileFormData;
    /** URL, который должен отображаться в основном аватаре. */
    displayAvatarUrl: string;
    /** Локальный preview URL выбранного файла аватара. */
    selectedAvatarPreviewUrl: string;
    /** Выбранный, но еще не сохраненный файл аватара. */
    avatarFile: File | null;
    /** Флаг сохранения профиля или удаления аватара. */
    isLoading: boolean;
    /** Ошибки полей формы профиля. */
    fieldErrors: ProfileFieldErrors;
    /** Обработчик изменения текстовых полей профиля. */
    onChange: ChangeEventHandler<HTMLInputElement | HTMLTextAreaElement>;
    /** Обработчик переключения булевых настроек профиля. */
    onToggle: (field: 'safeMode' | 'marketingNewsletterSubscribed' | 'technicalNewsletterSubscribed') => void;
    /** Обработчик выбора нового файла аватара. */
    onFileChange: ChangeEventHandler<HTMLInputElement>;
    /** Обработчик сброса локально выбранного файла аватара. */
    onClearSelectedAvatarFile: () => void;
    /** Обработчик отправки формы профиля. */
    onSubmit: FormEventHandler<HTMLFormElement>;
    /** Обработчик удаления текущего аватара. */
    onRemoveAvatar: () => Promise<void>;
}

/** Пропсы вкладки пользовательских настроек. */
export interface ProfileSettingsTabProps {
    /** Включен ли оптимизированный фон. */
    optimizedBackground: boolean;
    /** Настройки уведомлений notification-service. */
    notificationSettings: ProfileNotificationSettingsViewModel;
    /** Обработчик переключения оптимизированного фона. */
    onToggleOptimizedBackground: (value: boolean) => void;
}

/** Пропсы вкладки активных сессий. */
export interface ProfileSessionsTabProps {
    /** Список активных сессий пользователя. */
    sessions: ProfileSessionViewModel[];
    /** Флаг загрузки списка сессий. */
    sessionsLoading: boolean;
    /** Идентификатор сессии, которая сейчас завершается. */
    terminatingSessionId: string | null;
    /** Обработчик завершения сессии по UUID. */
    onTerminateSession: (sessionId: string) => void;
}
