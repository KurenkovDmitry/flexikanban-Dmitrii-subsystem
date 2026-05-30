/**
 * @module UseNotifications
 * @description Хук доступа к центру уведомлений о незакрытых и срочных задачах.
 */

import { useContext } from 'react';
import { NotificationContext } from './notification-context';

/**
 * Возвращает API центра уведомлений.
 * @throws {Error} Если хук используется вне `NotificationsProvider`.
 */
export function useNotifications() {
    const ctx = useContext(NotificationContext);
    if (!ctx) throw new Error('useNotifications must be used inside NotificationsProvider');
    return ctx;
}
