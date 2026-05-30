/**
 * @module ApiNotifications
 * @description API-слой для notification-service: настройки доставки и notices пользователя.
 */

import { apiClient } from './apiClient';
import type {
    AckNoticeResponse,
    DeleteScopeNotificationSettingsResponse,
    NotificationDeliveryGridResponse,
    NotificationScopeType,
    UpdateGlobalNotificationSettingsPayload,
    UpdateScopeNotificationSettingsPayload,
    UserNotificationSettings,
    UserNoticesResponse,
} from '../types/notifications';

const NOTIFICATIONS_BASE_URL = '/notifications';

/** API notification-service. */
export const notificationsApi = {
    /**
     * Загружает доступную серверную сетку delivery slots.
     * @returns Список слотов доставки
     */
    async getDeliveryGrid(): Promise<NotificationDeliveryGridResponse> {
        const response = await apiClient.get<NotificationDeliveryGridResponse>(
            `${NOTIFICATIONS_BASE_URL}/settings/grid`,
        );

        return response.data;
    },

    /**
     * Загружает настройки уведомлений пользователя.
     * @param userId - Идентификатор пользователя
     * @returns Глобальные настройки и override-настройки
     */
    async getSettings(userId: string): Promise<UserNotificationSettings> {
        const response = await apiClient.get<UserNotificationSettings>(
            `${NOTIFICATIONS_BASE_URL}/settings/${userId}`,
        );

        return response.data;
    },

    /**
     * Обновляет глобальные настройки уведомлений пользователя.
     * @param payload - Новые глобальные настройки
     * @returns Актуальные глобальные настройки
     */
    async updateGlobal(
        payload: UpdateGlobalNotificationSettingsPayload,
    ): Promise<UserNotificationSettings['global_settings']> {
        const response = await apiClient.put<UserNotificationSettings['global_settings']>(
            `${NOTIFICATIONS_BASE_URL}/settings/global`,
            payload,
        );

        return response.data;
    },

    /**
     * Обновляет override-настройку уведомлений для конкретной сущности.
     * @param scopeType - Тип сущности
     * @param scopeId - Идентификатор сущности
     * @param payload - Новые настройки сущности
     * @returns Актуальная override-настройка
     */
    async updateScope(
        scopeType: NotificationScopeType,
        scopeId: string,
        payload: UpdateScopeNotificationSettingsPayload,
    ): Promise<UserNotificationSettings['scope_preferences'][number]> {
        const response = await apiClient.put<UserNotificationSettings['scope_preferences'][number]>(
            `${NOTIFICATIONS_BASE_URL}/settings/${scopeType}/${scopeId}`,
            payload,
        );

        return response.data;
    },

    /**
     * Удаляет override-настройку уведомлений для конкретной сущности.
     * @param scopeType - Тип сущности
     * @param scopeId - Идентификатор сущности
     * @param userId - Идентификатор пользователя
     * @returns Результат удаления override-настройки
     */
    async deleteScope(
        scopeType: NotificationScopeType,
        scopeId: string,
        userId: string,
    ): Promise<DeleteScopeNotificationSettingsResponse> {
        const response = await apiClient.delete<DeleteScopeNotificationSettingsResponse>(
            `${NOTIFICATIONS_BASE_URL}/settings/${scopeType}/${scopeId}`,
            { params: { user_id: userId } },
        );

        return response.data;
    },

    /**
     * Загружает notices пользователя.
     * @param userId - Идентификатор пользователя
     * @param onlyActive - Вернуть только активные notices
     * @returns Список notices
     */
    async getNotices(userId: string, onlyActive = false): Promise<UserNoticesResponse> {
        const response = await apiClient.get<UserNoticesResponse>(
            `${NOTIFICATIONS_BASE_URL}/notices/${userId}`,
            { params: { only_active: onlyActive } },
        );

        return response.data;
    },

    /**
     * Подтверждает прочтение notice.
     * @param noticeId - Идентификатор notice
     * @param userId - Идентификатор пользователя
     * @returns Результат подтверждения
     */
    async ackNotice(noticeId: string, userId: string): Promise<AckNoticeResponse> {
        const response = await apiClient.post<AckNoticeResponse>(
            `${NOTIFICATIONS_BASE_URL}/notices/${noticeId}/ack`,
            null,
            { params: { user_id: userId } },
        );

        return response.data;
    },
};
