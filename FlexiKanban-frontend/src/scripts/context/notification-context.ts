/**
 * @module NotificationContextTypes
 * @description Типы и объект контекста центра уведомлений о задачах.
 */

import { createContext } from 'react';
import type { UserNotice } from '../types/notifications';

/** Значение контекста уведомлений приложения. */
export interface NotificationContextValue {
    /** Notices текущего пользователя. */
    notices: UserNotice[];
    /** Количество непрочитанных notices. */
    unreadCount: number;
    /** Загружается ли список notices. */
    isLoading: boolean;
    /** Повторно загружает notices текущего пользователя. */
    refreshNotices: () => Promise<void>;
    /** Подтверждает прочтение notice. */
    ackNotice: (noticeId: string) => Promise<void>;
}

/** React-контекст центра уведомлений. */
export const NotificationContext = createContext<NotificationContextValue | null>(null);
