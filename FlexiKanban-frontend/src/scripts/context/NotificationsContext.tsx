/**
 * @module NotificationsContext
 * @description Провайдер центра уведомлений: загружает notices после входа и дает действия для ack.
 */

import type { ReactNode } from 'react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { notificationsApi } from '../api/notifications';
import type { UserNotice } from '../types/notifications';
import { NotificationContext } from './notification-context';
import { useAuth } from './useAuth';

/** Пропсы провайдера уведомлений. */
interface NotificationsProviderProps {
    /** Дочерние элементы приложения. */
    children: ReactNode;
}

/**
 * Провайдер центра уведомлений о задачах.
 * @param props - Дочерние элементы приложения
 * @returns JSX-обертка с notification-контекстом
 */
export function NotificationsProvider({ children }: NotificationsProviderProps) {
    const { user, isLoggedIn } = useAuth();
    const [notices, setNotices] = useState<UserNotice[]>([]);
    const [isLoading, setIsLoading] = useState(false);
    const userId = user?.id;

    const refreshNotices = useCallback(async () => {
        if (!userId) {
            setNotices([]);
            return;
        }

        setIsLoading(true);

        try {
            const response = await notificationsApi.getNotices(userId);
            setNotices(response.notices ?? []);
        } catch (error) {
            console.error('Не удалось загрузить уведомления пользователя', error);
        } finally {
            setIsLoading(false);
        }
    }, [userId]);

    const ackNotice = useCallback(async (noticeId: string) => {
        if (!userId) {
            return;
        }

        try {
            const response = await notificationsApi.ackNotice(noticeId, userId);

            if (response.acknowledged) {
                setNotices((prev) => prev.map((notice) => (
                    notice.id === noticeId
                        ? { ...notice, acknowledged_at: notice.acknowledged_at ?? new Date().toISOString() }
                        : notice
                )));
            }
        } catch (error) {
            console.error('Не удалось подтвердить уведомление пользователя', error);
        }
    }, [userId]);

    useEffect(() => {
        if (!isLoggedIn || !userId) {
            setNotices([]);
            return;
        }

        void refreshNotices();
    }, [isLoggedIn, refreshNotices, userId]);

    const unreadCount = useMemo(
        () => notices.filter((notice) => !notice.acknowledged_at).length,
        [notices],
    );

    const contextValue = useMemo(() => ({
        notices,
        unreadCount,
        isLoading,
        refreshNotices,
        ackNotice,
    }), [ackNotice, isLoading, notices, refreshNotices, unreadCount]);

    return (
        <NotificationContext.Provider value={contextValue}>
            {children}
        </NotificationContext.Provider>
    );
}
