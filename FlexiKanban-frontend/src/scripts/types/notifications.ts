/**
 * @module TypesNotifications
 * @description Типы данных для notification-service: сетка доставки, настройки и пользовательские notices.
 */

/** Тип сущности, для которой можно задать override уведомлений. */
export type NotificationScopeType = 'project' | 'board' | 'column' | 'task';

/** Слот доставки уведомлений из серверной сетки. */
export interface NotificationDeliverySlot {
    /** Уникальный идентификатор слота. */
    id: string;
    /** Час доставки в локальной timezone пользователя. */
    hour: number;
    /** Минуты доставки в локальной timezone пользователя. */
    minute?: number;
    /** Человекочитаемая подпись слота. */
    label?: string;
    /** Активен ли слот для выбора. */
    enabled?: boolean;
}

/** Ответ со списком доступных слотов доставки. */
export interface NotificationDeliveryGridResponse {
    /** Доступные слоты доставки. */
    slots: NotificationDeliverySlot[];
    /** Общее количество слотов. */
    total: number;
}

/** Глобальные настройки уведомлений пользователя. */
export interface NotificationGlobalSettings {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Включена ли email-доставка. */
    email_enabled: boolean;
    /** Дал ли пользователь согласие на уведомления. */
    consent_granted?: boolean;
    /** Timezone пользователя. */
    timezone: string;
    /** Час доставки, если слот не выбран. */
    delivery_hour?: number | null;
    /** Идентификатор выбранного слота доставки. */
    delivery_slot_id?: string | null;
}

/** Override настроек уведомлений для конкретной сущности. */
export interface NotificationScopePreference {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Тип сущности override. */
    scope_type: NotificationScopeType;
    /** Идентификатор сущности override. */
    scope_id: string;
    /** Включена ли email-доставка для сущности. */
    email_enabled: boolean;
    /** Час доставки, если слот не выбран. */
    delivery_hour?: number | null;
    /** Идентификатор выбранного слота доставки. */
    delivery_slot_id?: string | null;
}

/** Полный ответ настроек уведомлений пользователя. */
export interface UserNotificationSettings {
    /** Глобальные настройки пользователя. */
    global_settings: NotificationGlobalSettings;
    /** Список override-настроек по сущностям. */
    scope_preferences: NotificationScopePreference[];
}

/** Payload обновления глобальных настроек уведомлений. */
export interface UpdateGlobalNotificationSettingsPayload {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Включена ли email-доставка. */
    email_enabled: boolean;
    /** Дал ли пользователь согласие на уведомления. */
    consent_granted: boolean;
    /** Timezone пользователя. */
    timezone: string;
    /** Час доставки, если слот не выбран. */
    delivery_hour?: number | null;
    /** Идентификатор выбранного слота доставки. */
    delivery_slot_id?: string | null;
}

/** Payload обновления override-настроек уведомлений. */
export interface UpdateScopeNotificationSettingsPayload {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Включена ли email-доставка для сущности. */
    email_enabled: boolean;
    /** Час доставки, если слот не выбран. */
    delivery_hour?: number | null;
    /** Идентификатор выбранного слота доставки. */
    delivery_slot_id?: string | null;
}

/** Ответ удаления override-настройки уведомлений. */
export interface DeleteScopeNotificationSettingsResponse {
    /** Было ли удалено индивидуальное правило. */
    deleted: boolean;
}

/** Уведомление пользователя о незакрытой или срочной задаче. */
export interface UserNotice {
    /** Уникальный идентификатор уведомления. */
    id: string;
    /** Тип уведомления на стороне notification-service. */
    notice_type: string;
    /** Заголовок уведомления. */
    title: string;
    /** Текст уведомления. */
    message: string;
    /** Дополнительные данные уведомления. */
    payload?: Record<string, unknown> | null;
    /** Дата создания уведомления. */
    created_at: string;
    /** Дата подтверждения прочтения или `null`, если уведомление новое. */
    acknowledged_at?: string | null;
}

/** Ответ со списком уведомлений пользователя. */
export interface UserNoticesResponse {
    /** Идентификатор пользователя. */
    user_id: string;
    /** Список уведомлений. */
    notices: UserNotice[];
    /** Общее количество уведомлений. */
    total: number;
}

/** Ответ подтверждения прочтения уведомления. */
export interface AckNoticeResponse {
    /** Было ли уведомление успешно подтверждено. */
    acknowledged: boolean;
}
