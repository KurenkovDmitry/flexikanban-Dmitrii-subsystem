/**
 * @module HooksUseSessions
 * @description Presenter-хук для управления активными сессиями пользователя.
 * Загружает список сессий с бэкенда и предоставляет действие завершения сессии.
 */

import { useCallback, useEffect, useRef, useState } from 'react';

import { authApi } from '../../../api/auth';
import { useToast } from '../../../context/useToast';
import type { UserSessionResponse } from '../../../types/auth';
import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileSessionViewModel } from '../types/profile';

/** Регулярное выражение для определения мобильного устройства по User-Agent. */
const MOBILE_DEVICE_REGEX = /mobile|android|iphone|ipad/i;

/**
 * Приводит строку клиента к типу устройства для иконки.
 * @param client - Строка клиента из backend
 * @returns Тип устройства для отображения
 */
const getSessionDeviceType = (client: string): ProfileSessionViewModel['deviceType'] => {
    return MOBILE_DEVICE_REGEX.test(client) ? 'mobile' : 'desktop';
};

/**
 * Форматирует дату последней активности сессии так же, как это делалось в старом view.
 * @param lastUsedAt - ISO-строка даты последней активности
 * @returns Готовая подпись для UI
 */
const formatSessionLastUsedLabel = (lastUsedAt: string): string => {
    const formattedDate = new Date(lastUsedAt).toLocaleString('ru-RU', {
        day: '2-digit',
        month: '2-digit',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
    });

    return `${PROFILE_PAGE_TEXT.lastActivityPrefix} ${formattedDate}`;
};

/**
 * Преобразует backend-модель сессии в готовую модель для view.
 * @param session - Данные сессии из backend
 * @returns Готовая модель сессии для UI
 */
const mapSessionToViewModel = (session: UserSessionResponse): ProfileSessionViewModel => {
    const clientLabel = session.client || PROFILE_PAGE_TEXT.unknownDeviceLabel;

    return {
        id: session.id,
        clientLabel,
        lastUsedLabel: formatSessionLastUsedLabel(session.lastUsedAt),
        isCurrent: session.current,
        deviceType: getSessionDeviceType(clientLabel),
    };
};

/**
 * Presenter-хук страницы активных сессий.
 * @returns Состояние сессий и обработчик завершения сессии
 */
export const useSessionsPresenter = () => {
    const { addToast } = useToast();
    const isMountedRef = useRef(true);

    const [sessions, setSessions] = useState<ProfileSessionViewModel[]>([]);
    const [isLoading, setIsLoading] = useState(false);
    const [terminatingId, setTerminatingId] = useState<string | null>(null);

    useEffect(() => {
        isMountedRef.current = true;

        return () => {
            isMountedRef.current = false;
        };
    }, []);

    /**
     * Загружает список активных сессий с бэкенда.
     */
    const loadSessions = useCallback(async () => {
        if (isMountedRef.current) {
            setIsLoading(true);
        }

        try {
            const data = await authApi.getSessions();

            if (!isMountedRef.current) {
                return;
            }

            setSessions(data.sessions.map(mapSessionToViewModel));
        } catch {
            if (isMountedRef.current) {
                addToast('Не удалось загрузить список сессий', 'error');
            }
        } finally {
            if (isMountedRef.current) {
                setIsLoading(false);
            }
        }
    }, [addToast]);

    useEffect(() => {
        void loadSessions();
    }, [loadSessions]);

    /**
     * Завершает конкретную сессию по UUID и после успеха перезагружает список.
     * @param sessionId - UUID сессии для завершения
     */
    const handleTerminateSession = useCallback(async (sessionId: string) => {
        if (isMountedRef.current) {
            setTerminatingId(sessionId);
        }

        try {
            await authApi.terminateSession(sessionId);

            if (isMountedRef.current) {
                addToast('Сессия успешно завершена', 'success');
            }

            await loadSessions();
        } catch {
            if (isMountedRef.current) {
                addToast('Не удалось завершить сессию', 'error');
            }
        } finally {
            if (isMountedRef.current) {
                setTerminatingId(null);
            }
        }
    }, [addToast, loadSessions]);

    return {
        sessions,
        isLoading,
        terminatingId,
        handleTerminateSession,
    };
};
