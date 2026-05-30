/**
 * @module UtilsAuthValidation
 * @description Общие валидаторы для auth-форм проекта.
 */

/**
 * Валидирует email по тем же базовым правилам, что и backend.
 * @param email - Значение email для проверки
 * @returns Сообщение об ошибке или пустую строку
 */
export const validateEmail = (email: string): string => {
    const regex = /^[A-Za-z0-9+_.-]+@(.+)$/;

    return regex.test(email) ? '' : 'Неверный email';
};

/**
 * Валидирует пароль по тем же базовым правилам, что и backend.
 * @param password - Значение пароля для проверки
 * @returns Сообщение об ошибке или пустую строку
 */
export const validatePassword = (password: string): string => {
    if (password.length < 8 || password.length > 100) return 'Пароль должен быть от 8 до 100 символов';
    if (!/[A-ZА-ЯЁ]/.test(password)) return 'Пароль должен содержать хотя бы одну заглавную букву';
    if (!/[0-9]/.test(password)) return 'Пароль должен содержать хотя бы одну цифру';
    if (!/[a-zа-яё]/.test(password)) return 'Пароль должен содержать хотя бы одну строчную букву';

    return '';
};
