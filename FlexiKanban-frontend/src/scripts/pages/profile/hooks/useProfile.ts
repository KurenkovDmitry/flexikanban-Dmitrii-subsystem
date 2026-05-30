/**
 * @module HooksUseProfile
 * @description Хук с логикой формы профиля, загрузки и удаления аватара пользователя.
 */

import {
    useEffect,
    useRef,
    useState,
    type ChangeEvent,
    type FormEvent,
} from 'react';

import { authApi } from '../../../api/auth';
import { useAuth } from '../../../context/useAuth';
import { useToast } from '../../../context/useToast';
import type { UpdateUserRequest, UserProfile } from '../../../types/auth';
import { extractAuthFormError } from '../../../utils/authFormError';
import { validatePassword } from '../../../utils/authValidation';
import {
    PROFILE_AVATAR_FILE_CONSTRAINTS,
    validateSelectedFile,
} from '../../../utils/fileValidation';
import {
    isDefaultAvatarUrl,
    isInlineMediaUrl,
    normalizeMediaUrl,
} from '../../../utils/mediaUrl';
import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileFieldErrors, ProfileFormData } from '../types/profile';

/** Допустимые символы для имени пользователя. */
const NAME_REGEX = /^[a-zA-Zа-яА-ЯёЁ0-9_\-\s]+$/;

/** Пустое состояние формы профиля до загрузки пользователя. */
const EMPTY_PROFILE_FORM_DATA: ProfileFormData = {
    name: '',
    email: '',
    newPassword: '',
    confirmNewPassword: '',
    avatarUrl: '',
    safeMode: false,
    marketingNewsletterSubscribed: false,
    technicalNewsletterSubscribed: false,
    locked: false,
    enable: false,
};

/**
 * Валидирует имя пользователя.
 * @param name - Значение поля имени
 * @returns Текст ошибки или `undefined`, если имя корректно
 */
const validateName = (name: string): string | undefined => {
    const trimmed = name.trim();

    if (!trimmed) return 'Имя не может быть пустым';
    if (trimmed.length < 2 || trimmed.length > 50) return 'Имя должно быть от 2 до 50 символов';
    if (!NAME_REGEX.test(trimmed)) return 'Имя содержит недопустимые символы';

    return undefined;
};

/**
 * Проверяет, начал ли пользователь сценарий смены пароля.
 * @param formData - Текущее состояние формы профиля
 * @returns `true`, если хотя бы одно поле пароля заполнено
 */
const isPasswordChangeRequested = (formData: ProfileFormData): boolean =>
    formData.newPassword.length > 0 || formData.confirmNewPassword.length > 0;

/**
 * Валидирует пару полей нового пароля.
 * @param newPassword - Новый пароль
 * @param confirmNewPassword - Повтор нового пароля
 * @returns Ошибки полей пароля или пустой объект
 */
const validatePasswordPair = (
    newPassword: string,
    confirmNewPassword: string,
): Pick<ProfileFieldErrors, 'newPassword' | 'confirmNewPassword'> => {
    const passwordChangeRequested = newPassword.length > 0 || confirmNewPassword.length > 0;

    if (!passwordChangeRequested) {
        return {
            newPassword: undefined,
            confirmNewPassword: undefined,
        };
    }

    const passwordError = newPassword ? validatePassword(newPassword) : 'Введите новый пароль';
    let confirmPasswordError: string | undefined;

    if (!confirmNewPassword) {
        confirmPasswordError = 'Повторите новый пароль';
    } else if (newPassword && newPassword !== confirmNewPassword) {
        confirmPasswordError = 'Пароли не совпадают';
    }

    return {
        newPassword: passwordError || undefined,
        confirmNewPassword: confirmPasswordError,
    };
};

/**
 * Валидирует все поля профиля перед отправкой на backend.
 * @param formData - Текущее состояние формы профиля
 * @returns Объект ошибок формы
 */
const validateProfileForm = (formData: ProfileFormData): ProfileFieldErrors => ({
    name: validateName(formData.name),
    ...validatePasswordPair(formData.newPassword, formData.confirmNewPassword),
});

/**
 * Определяет наличие блокирующих ошибок формы.
 * @param fieldErrors - Текущее состояние ошибок формы
 * @returns `true`, если в форме есть хотя бы одна ошибка
 */
const hasProfileFieldErrors = (fieldErrors: ProfileFieldErrors): boolean =>
    Object.values(fieldErrors).some(Boolean);

/**
 * Раскладывает ошибку backend по полю профиля, если сообщение достаточно однозначное.
 * @param message - Сообщение ошибки backend
 * @returns Ошибка конкретного поля или `null`
 */
const mapProfileUpdateErrorToFieldErrors = (message: string): ProfileFieldErrors | null => {
    if (message.startsWith('Имя ')) {
        return { name: message };
    }

    if (message.startsWith('Пароль ')) {
        return { newPassword: message };
    }

    return null;
};

/**
 * Возвращает актуальный URL аватара пользователя с учетом legacy-поля.
 * @param profile - Профиль пользователя или его часть
 * @returns Строка URL аватара либо пустая строка
 */
const getAvatarUrl = (profile?: Partial<UserProfile> | null): string =>
    profile?.avatarUrl ?? profile?.avatar_url ?? '';

/**
 * Приводит профиль пользователя к нормализованной модели формы.
 * @param profile - Профиль пользователя или `null`
 * @returns Нормализованное состояние формы профиля
 */
const mapProfileToFormData = (profile?: Partial<UserProfile> | null): ProfileFormData => {
    if (!profile) {
        return EMPTY_PROFILE_FORM_DATA;
    }

    return {
        name: profile.name ?? profile.username ?? '',
        email: profile.email ?? '',
        newPassword: '',
        confirmNewPassword: '',
        avatarUrl: getAvatarUrl(profile),
        safeMode: profile.safeMode ?? false,
        marketingNewsletterSubscribed: profile.marketingNewsletterSubscribed ?? false,
        technicalNewsletterSubscribed: profile.technicalNewsletterSubscribed ?? false,
        locked: profile.locked ?? false,
        enable: profile.enable ?? false,
    };
};

/**
 * Проверяет, может ли браузер реально открыть новый URL аватара после обновления профиля.
 * @param avatarUrl - Новый URL аватара из ответа backend
 * @returns `true`, если изображение загружается или пользовательского аватара нет
 */
const canLoadAvatarInBrowser = async (avatarUrl?: string): Promise<boolean> => {
    const trimmedAvatarUrl = avatarUrl?.trim();

    if (!trimmedAvatarUrl || isDefaultAvatarUrl(trimmedAvatarUrl) || isInlineMediaUrl(trimmedAvatarUrl)) {
        return true;
    }

    const normalizedAvatarUrl = normalizeMediaUrl(trimmedAvatarUrl);

    return new Promise((resolve) => {
        const image = new Image();
        image.onload = () => resolve(true);
        image.onerror = () => resolve(false);
        image.src = normalizedAvatarUrl;
    });
};

/**
 * Управляет состоянием страницы профиля и синхронизирует обновления с backend.
 * @returns Обработчики и состояние формы профиля
 */
export const useProfilePresenter = () => {
    const { user, updateUser } = useAuth();
    const { addToast } = useToast();
    const isMountedRef = useRef(true);
    const previewObjectUrlRef = useRef<string | null>(null);

    const [formData, setFormData] = useState<ProfileFormData>(EMPTY_PROFILE_FORM_DATA);
    const [avatarFile, setAvatarFile] = useState<File | null>(null);
    const [selectedAvatarPreviewUrl, setSelectedAvatarPreviewUrl] = useState('');
    const [isLoading, setIsLoading] = useState(false);
    const [fieldErrors, setFieldErrors] = useState<ProfileFieldErrors>({});

    useEffect(() => {
        document.title = PROFILE_PAGE_TEXT.documentTitle;
    }, []);

    useEffect(() => {
        isMountedRef.current = true;

        return () => {
            isMountedRef.current = false;
        };
    }, []);

    useEffect(() => {
        if (!user) {
            return;
        }

        setFormData(mapProfileToFormData(user));
    }, [user]);

    /**
     * Освобождает локальный object URL предпросмотра и при необходимости очищает состояние preview.
     * @param shouldResetState - Нужно ли дополнительно сбросить state с preview URL
     */
    const clearSelectedAvatarPreview = (shouldResetState: boolean = true) => {
        if (previewObjectUrlRef.current) {
            URL.revokeObjectURL(previewObjectUrlRef.current);
            previewObjectUrlRef.current = null;
        }

        if (shouldResetState && isMountedRef.current) {
            setSelectedAvatarPreviewUrl('');
        }
    };

    useEffect(() => {
        return () => {
            if (previewObjectUrlRef.current) {
                URL.revokeObjectURL(previewObjectUrlRef.current);
                previewObjectUrlRef.current = null;
            }
        };
    }, []);

    /**
     * Обновляет текстовые поля формы.
     * @param event - DOM-событие изменения поля
     */
    const handleChange = (event: ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
        const { name, value } = event.target;
        const nextFormData = { ...formData, [name]: value };

        setFormData(nextFormData);

        if (name === 'name') {
            setFieldErrors((previousErrors) => ({ ...previousErrors, name: validateName(value) }));
        }

        if (name === 'newPassword' || name === 'confirmNewPassword') {
            setFieldErrors((previousErrors) => ({
                ...previousErrors,
                ...validatePasswordPair(nextFormData.newPassword, nextFormData.confirmNewPassword),
            }));
        }
    };

    /**
     * Переключает булевы настройки профиля.
     * @param field - Имя переключаемого поля
     */
    const handleToggle = (field: 'safeMode' | 'marketingNewsletterSubscribed' | 'technicalNewsletterSubscribed') => {
        setFormData((previousState) => ({
            ...previousState,
            [field]: !previousState[field],
        }));
    };

    /**
     * Сохраняет изменения профиля и, при наличии, новый файл аватара.
     * @param event - Событие отправки формы
     */
    const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        const nextFieldErrors = validateProfileForm(formData);
        if (hasProfileFieldErrors(nextFieldErrors)) {
            setFieldErrors(nextFieldErrors);
            return;
        }

        if (isMountedRef.current) {
            setIsLoading(true);
        }

        const payload: UpdateUserRequest = {
            name: formData.name.trim(),
            safeMode: formData.safeMode,
            marketingNewsletterSubscribed: formData.marketingNewsletterSubscribed,
            technicalNewsletterSubscribed: formData.technicalNewsletterSubscribed,
        };
        const shouldUpdatePassword = isPasswordChangeRequested(formData);

        if (shouldUpdatePassword) {
            payload.password = formData.newPassword;
        }

        try {
            const updateResponse = await authApi.updateProfile(payload, avatarFile || undefined);

            if (!updateResponse.success) {
                throw new Error(updateResponse.message);
            }

            // Сохраняем перевыпущенный access token до следующего запроса профиля.
            if (updateResponse.accessToken) {
                localStorage.setItem('access_token', updateResponse.accessToken);
            }

            const refreshedUser = await authApi.getMe();
            const refreshedAvatarUrl = getAvatarUrl(refreshedUser);
            const previousAvatarUrl = getAvatarUrl(user);
            const avatarIsAvailable = await canLoadAvatarInBrowser(refreshedAvatarUrl);

            if (!isMountedRef.current) {
                return;
            }

            // Если backend сохранил профиль, но новый файл не открывается по /avatars,
            // оставляем прежний avatarUrl и явно сообщаем о проблеме пользователю.
            if (!avatarIsAvailable) {
                const nextUserState = previousAvatarUrl
                    ? { ...refreshedUser, avatarUrl: previousAvatarUrl, avatar_url: previousAvatarUrl }
                    : refreshedUser;

                updateUser(nextUserState);
                setFormData(mapProfileToFormData(nextUserState));

                console.error('Новый аватар недоступен после обновления профиля', {
                    avatarUrl: refreshedAvatarUrl,
                });
                if (shouldUpdatePassword) {
                    addToast(PROFILE_PAGE_TEXT.passwordUpdatedToast, 'success');
                }
                addToast('Профиль обновлен, но новый аватар недоступен. Проверьте маршрут /avatars на сервере.', 'info');
            } else {
                updateUser(refreshedUser);
                setFormData(mapProfileToFormData(refreshedUser));
                addToast(
                    shouldUpdatePassword
                        ? PROFILE_PAGE_TEXT.passwordUpdatedToast
                        : PROFILE_PAGE_TEXT.profileUpdatedToast,
                    'success',
                );
            }

            clearSelectedAvatarPreview();
            setAvatarFile(null);
        } catch (error) {
            console.error('Ошибка обновления профиля', error);

            if (isMountedRef.current) {
                const normalizedError = extractAuthFormError(error, PROFILE_PAGE_TEXT.submitErrorMessage);
                const profileFieldErrors = mapProfileUpdateErrorToFieldErrors(normalizedError.message);

                if (profileFieldErrors) {
                    setFieldErrors((previousErrors) => ({ ...previousErrors, ...profileFieldErrors }));
                }

                addToast(normalizedError.message, 'error');
            }
        } finally {
            if (isMountedRef.current) {
                setIsLoading(false);
            }
        }
    };

    /**
     * Обрабатывает выбор нового файла аватара и подготавливает локальное превью.
     * @param event - DOM-событие выбора файла
     */
    const handleFileChange = (event: ChangeEvent<HTMLInputElement>) => {
        const input = event.target;
        const file = input.files?.[0];

        if (!file) {
            clearSelectedAvatarPreview();
            setAvatarFile(null);
            return;
        }

        void (async () => {
            const validationError = await validateSelectedFile(file, PROFILE_AVATAR_FILE_CONSTRAINTS);
            if (validationError) {
                addToast(validationError, 'error');
                input.value = '';
                return;
            }

            if (!isMountedRef.current) {
                return;
            }

            clearSelectedAvatarPreview();

            const objectUrl = URL.createObjectURL(file);
            previewObjectUrlRef.current = objectUrl;

            setSelectedAvatarPreviewUrl(objectUrl);
            setAvatarFile(file);
        })();
    };

    /**
     * Сбрасывает локально выбранный, но ещё не сохраненный файл аватара.
     */
    const handleClearSelectedAvatarFile = () => {
        clearSelectedAvatarPreview();
        setAvatarFile(null);
    };

    /**
     * Удаляет текущий аватар через отдельный backend-endpoint.
     */
    const handleRemoveAvatar = async () => {
        if (isMountedRef.current) {
            setIsLoading(true);
            clearSelectedAvatarPreview();
            setAvatarFile(null);
        }

        try {
            await authApi.deleteProfileAvatar();

            const fallbackUserState = user
                ? { ...user, avatarUrl: '', avatar_url: '' }
                : null;

            try {
                const refreshedUser = await authApi.getMe();

                if (!isMountedRef.current) {
                    return;
                }

                updateUser(refreshedUser);
                setFormData(mapProfileToFormData(refreshedUser));
            } catch (refreshError) {
                if (!isMountedRef.current) {
                    return;
                }

                if (fallbackUserState) {
                    updateUser(fallbackUserState);
                    setFormData(mapProfileToFormData(fallbackUserState));
                } else {
                    setFormData((previousState) => ({
                        ...previousState,
                        avatarUrl: '',
                    }));
                }

                console.error('Не удалось перечитать профиль после удаления аватара', refreshError);
            }

            if (isMountedRef.current) {
                addToast('Аватар успешно удален', 'success');
            }
        } catch (error) {
            console.error('Ошибка удаления аватара', error);

            if (isMountedRef.current) {
                addToast('Ошибка при удалении аватара', 'error');
            }
        } finally {
            if (isMountedRef.current) {
                setIsLoading(false);
            }
        }
    };

    return {
        formData,
        displayAvatarUrl: formData.avatarUrl,
        selectedAvatarPreviewUrl,
        avatarFile,
        isLoading,
        fieldErrors,
        onChange: handleChange,
        onToggle: handleToggle,
        onFileChange: handleFileChange,
        onClearSelectedAvatarFile: handleClearSelectedAvatarFile,
        onSubmit: handleSubmit,
        onRemoveAvatar: handleRemoveAvatar,
    };
};
