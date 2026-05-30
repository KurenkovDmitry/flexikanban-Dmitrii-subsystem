/**
 * @module UtilsAuthFormError
 * @description Утилиты нормализации ответов API для форм авторизации и регистрации.
 */

import axios from 'axios';

/** Нормализованные данные ошибки auth-формы. */
export interface AuthFormErrorDetails {
    /** Текст, который можно безопасно показать пользователю. */
    message: string;
    /** Машинный код ошибки, если сервер его передал. */
    code?: string;
    /** Время ожидания перед повторной попыткой в секундах. */
    retryAfterSeconds?: number;
}

/** Структура объектного ответа с ошибкой от backend. */
interface AuthErrorResponsePayload {
    /** Текст ошибки в поле `message`. */
    message?: string;
    /** Текст ошибки в поле `error`. */
    error?: string;
    /** Машинный код ошибки. */
    code?: string;
    /** Количество секунд до следующей разрешённой попытки. */
    retry_after_seconds?: number;
}

/**
 * Извлекает из ошибки запроса унифицированное сообщение и служебные поля.
 * @param error - Ошибка запроса
 * @param fallbackMessage - Сообщение по умолчанию
 * @returns Нормализованное описание ошибки
 */
export function extractAuthFormError(error: unknown, fallbackMessage: string): AuthFormErrorDetails {
    if (!axios.isAxiosError(error)) {
        return {
            message: error instanceof Error && error.message ? error.message : fallbackMessage,
        };
    }

    const normalizedPayload = normalizeAuthErrorPayload(error.response?.data);

    return {
        message: normalizedPayload.message || error.message || fallbackMessage,
        code: normalizedPayload.code,
        retryAfterSeconds: normalizedPayload.retryAfterSeconds,
    };
}

/**
 * Проверяет, что значение похоже на объект.
 * @param value - Проверяемое значение
 * @returns `true`, если значение является объектом
 */
function isRecord(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null;
}

/**
 * Нормализует payload ошибки вне зависимости от того, пришёл он строкой или объектом.
 * @param data - Тело ответа с ошибкой
 * @returns Нормализованное описание ошибки
 */
function normalizeAuthErrorPayload(data: unknown): AuthFormErrorDetails {
    if (typeof data === 'string') {
        return { message: data.trim() };
    }

    if (!isRecord(data)) {
        return { message: '' };
    }

    const payload = data as AuthErrorResponsePayload;
    const message = typeof payload.error === 'string' && payload.error.trim()
        ? payload.error.trim()
        : typeof payload.message === 'string'
            ? payload.message.trim()
            : '';

    return {
        message,
        code: typeof payload.code === 'string' ? payload.code : undefined,
        retryAfterSeconds: typeof payload.retry_after_seconds === 'number'
            ? payload.retry_after_seconds
            : undefined,
    };
}
