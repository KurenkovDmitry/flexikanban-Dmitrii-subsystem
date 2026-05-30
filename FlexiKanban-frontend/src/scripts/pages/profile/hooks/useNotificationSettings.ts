/**
 * @module UseNotificationSettings
 * @description Presenter настроек notification-service для вкладки профиля.
 */

import { useCallback, useEffect, useMemo, useState } from 'react';
import { notificationsApi } from '../../../api/notifications';
import { useAuth } from '../../../context/useAuth';
import { useToast } from '../../../context/useToast';
import { notificationScopeOptionsApi } from '../api/notificationScopeOptionsApi';
import type {
    NotificationDeliverySlot,
    NotificationGlobalSettings,
    NotificationScopePreference,
    NotificationScopeType,
    UserNotificationSettings,
} from '../../../types/notifications';
import type {
    ProfileNotificationGlobalForm,
    ProfileNotificationScopeOption,
    ProfileNotificationScopeForm,
    ProfileNotificationSettingsViewModel,
} from '../types/profile';

const DEFAULT_SCOPE_TYPE: NotificationScopeType = 'project';
const FALLBACK_SLOT_ID_PREFIX = 'fallback-hour-';
const FALLBACK_DELIVERY_HOURS = [9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21];
const EMPTY_SCOPE_OPTIONS: ProfileNotificationScopeOption[] = [];

/** Нормализованный ответ настроек уведомлений для формы профиля. */
interface NormalizedNotificationSettings {
    /** Глобальные настройки пользователя. */
    globalSettings: NotificationGlobalSettings;
    /** Индивидуальные настройки по сущностям. */
    scopePreferences: NotificationScopePreference[];
}

/** Проверяет, что значение является объектом. */
const isRecord = (value: unknown): value is Record<string, unknown> => (
    typeof value === 'object' && value !== null
);

/**
 * Безопасно читает строковое поле из внешнего ответа.
 * @param source - Объект внешнего ответа
 * @param key - Имя поля
 * @returns Строка или `undefined`
 */
const readString = (source: Record<string, unknown>, key: string): string | undefined => {
    const value = source[key];

    return typeof value === 'string' ? value : undefined;
};

/**
 * Безопасно читает булево поле из внешнего ответа.
 * @param source - Объект внешнего ответа
 * @param key - Имя поля
 * @returns Булево значение или `undefined`
 */
const readBoolean = (source: Record<string, unknown>, key: string): boolean | undefined => {
    const value = source[key];

    return typeof value === 'boolean' ? value : undefined;
};

/**
 * Безопасно читает строку или пустое значение из внешнего ответа.
 * @param source - Объект внешнего ответа
 * @param key - Имя поля
 * @returns Строка, `null` или `undefined`
 */
const readNullableString = (
    source: Record<string, unknown>,
    key: string,
): string | null | undefined => {
    const value = source[key];

    if (value === null || typeof value === 'string') {
        return value;
    }

    return undefined;
};

/**
 * Безопасно читает число или пустое значение из внешнего ответа.
 * @param source - Объект внешнего ответа
 * @param key - Имя поля
 * @returns Число, `null` или `undefined`
 */
const readNullableNumber = (
    source: Record<string, unknown>,
    key: string,
): number | null | undefined => {
    const value = source[key];

    if (value === null || typeof value === 'number') {
        return value;
    }

    return undefined;
};

/**
 * Безопасно читает числовое поле из внешнего ответа.
 * @param source - Объект внешнего ответа
 * @param key - Имя поля
 * @returns Число или `undefined`
 */
const readNumber = (source: Record<string, unknown>, key: string): number | undefined => {
    const value = source[key];

    return typeof value === 'number' ? value : undefined;
};

/**
 * Проверяет тип сущности для индивидуальных настроек уведомлений.
 * @param value - Значение из внешнего ответа
 * @returns Является ли значение допустимым типом сущности
 */
const isNotificationScopeType = (value: unknown): value is NotificationScopeType => (
    value === 'project' || value === 'board' || value === 'column' || value === 'task'
);

/**
 * Нормализует сохраненную индивидуальную настройку уведомлений из ответа сервиса.
 * @param value - Значение из внешнего ответа
 * @param fallbackUserId - Идентификатор текущего пользователя для ответов без user_id
 * @returns Настройка сущности или `null`
 */
const normalizeScopePreference = (
    value: unknown,
    fallbackUserId: string,
): NotificationScopePreference | null => {
    if (!isRecord(value)) {
        return null;
    }

    const scopeType = value.scope_type;
    const scopeId = readString(value, 'scope_id');
    const emailEnabled = readBoolean(value, 'email_enabled');

    if (!isNotificationScopeType(scopeType) || !scopeId || typeof emailEnabled !== 'boolean') {
        return null;
    }

    return {
        user_id: readString(value, 'user_id') || fallbackUserId,
        scope_type: scopeType,
        scope_id: scopeId,
        email_enabled: emailEnabled,
        delivery_hour: readNullableNumber(value, 'delivery_hour') ?? null,
        delivery_slot_id: readNullableString(value, 'delivery_slot_id') ?? null,
    };
};

/**
 * Проверяет временной слот доставки из внешнего ответа.
 * @param value - Значение из внешнего ответа
 * @returns Является ли значение временным слотом доставки
 */
const isNotificationDeliverySlot = (value: unknown): value is NotificationDeliverySlot => {
    if (!isRecord(value)) {
        return false;
    }

    return Boolean(readString(value, 'id')) && typeof readNumber(value, 'hour') === 'number';
};

/**
 * Возвращает timezone браузера или безопасное значение по умолчанию.
 * @returns Название timezone
 */
const getDefaultTimezone = (): string => {
    try {
        return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
    } catch {
        return 'UTC';
    }
};

/**
 * Возвращает объект глобальных настроек из полного или плоского ответа API.
 * @param response - Ответ notification-service
 * @returns Объект с глобальными настройками
 */
const getGlobalSettingsRecord = (response: unknown): Record<string, unknown> => {
    if (!isRecord(response)) {
        return {};
    }

    const nestedSettings = response.global_settings;

    return isRecord(nestedSettings) ? nestedSettings : response;
};

/**
 * Нормализует ответ настроек уведомлений, потому что сервер может вернуть как полный объект,
 * так и плоские глобальные настройки.
 * @param response - Ответ notification-service
 * @param fallbackUserId - Идентификатор текущего пользователя
 * @returns Безопасная модель для формы профиля
 */
const normalizeNotificationSettings = (
    response: UserNotificationSettings | NotificationGlobalSettings | unknown,
    fallbackUserId: string,
): NormalizedNotificationSettings => {
    const responseRecord = isRecord(response) ? response : {};
    const globalRecord = getGlobalSettingsRecord(response);
    const emailEnabled = readBoolean(globalRecord, 'email_enabled') ?? true;
    const timezone = readString(globalRecord, 'timezone') || getDefaultTimezone();
    const scopePreferencesValue = responseRecord.scope_preferences;

    return {
        globalSettings: {
            user_id: readString(globalRecord, 'user_id') || fallbackUserId,
            email_enabled: emailEnabled,
            consent_granted: readBoolean(globalRecord, 'consent_granted') ?? emailEnabled,
            timezone,
            delivery_hour: readNullableNumber(globalRecord, 'delivery_hour') ?? null,
            delivery_slot_id: readNullableString(globalRecord, 'delivery_slot_id') ?? null,
        },
        scopePreferences: Array.isArray(scopePreferencesValue)
            ? scopePreferencesValue
                .map((value) => normalizeScopePreference(value, fallbackUserId))
                .filter((preference): preference is NotificationScopePreference => preference !== null)
            : [],
    };
};

/**
 * Собирает резервную сетку часов, если сервис не вернул список слотов.
 * @returns Резервные временные слоты
 */
const createFallbackDeliverySlots = (): NotificationDeliverySlot[] => (
    FALLBACK_DELIVERY_HOURS.map((hour) => ({
        id: `${FALLBACK_SLOT_ID_PREFIX}${hour}`,
        hour,
        minute: 0,
        label: `${String(hour).padStart(2, '0')}:00`,
    }))
);

/**
 * Нормализует сетку времени из ответа сервиса уведомлений.
 * @param response - Ответ сервиса уведомлений
 * @returns Список временных слотов
 */
const normalizeDeliveryGrid = (response: unknown): NotificationDeliverySlot[] => {
    const candidate = (() => {
        if (Array.isArray(response)) {
            return response;
        }

        if (!isRecord(response)) {
            return [];
        }

        if (Array.isArray(response.slots)) {
            return response.slots;
        }

        if (Array.isArray(response.delivery_slots)) {
            return response.delivery_slots;
        }

        if (Array.isArray(response.items)) {
            return response.items;
        }

        return [];
    })();
    const normalizedSlots = candidate.filter(isNotificationDeliverySlot);

    return normalizedSlots.length > 0 ? normalizedSlots : createFallbackDeliverySlots();
};

/**
 * Проверяет, что слот создан фронтом как резервный час без серверного идентификатора.
 * @param slot - Временной слот доставки
 * @returns Является ли слот резервным
 */
const isFallbackDeliverySlot = (slot?: NotificationDeliverySlot): boolean => (
    Boolean(slot?.id.startsWith(FALLBACK_SLOT_ID_PREFIX))
);

/**
 * Находит подходящий delivery slot по id или часу доставки.
 * @param slots - Доступные slots
 * @param slotId - Сохраненный id slot
 * @param deliveryHour - Сохраненный час доставки
 * @returns Идентификатор slot или пустая строка
 */
const resolveSlotId = (
    slots: NotificationDeliverySlot[],
    slotId?: string | null,
    deliveryHour?: number | null,
): string => {
    if (slotId && slots.some((slot) => slot.id === slotId)) {
        return slotId;
    }

    const matchedByHour = slots.find((slot) => slot.hour === deliveryHour);

    return matchedByHour?.id ?? slots[0]?.id ?? '';
};

/**
 * Возвращает slot по выбранному id.
 * @param slots - Доступные slots
 * @param slotId - Идентификатор выбранного slot
 * @returns Slot или `undefined`
 */
const getSelectedSlot = (
    slots: NotificationDeliverySlot[],
    slotId: string,
): NotificationDeliverySlot | undefined => slots.find((slot) => slot.id === slotId);

/**
 * Собирает начальное состояние глобальной формы уведомлений.
 * @returns Начальная форма глобальных настроек
 */
const createInitialGlobalForm = (): ProfileNotificationGlobalForm => ({
    emailEnabled: true,
    timezone: getDefaultTimezone(),
    deliverySlotId: '',
});

/**
 * Собирает начальное состояние формы override-настройки уведомлений.
 * @returns Начальная форма override-настройки
 */
const createInitialScopeForm = (): ProfileNotificationScopeForm => ({
    scopeType: DEFAULT_SCOPE_TYPE,
    scopeId: '',
    emailEnabled: true,
    deliverySlotId: '',
});

/**
 * Управляет настройками notification-service в профиле пользователя.
 * @returns View-model вкладки настроек уведомлений
 */
export const useNotificationSettings = (): ProfileNotificationSettingsViewModel => {
    const { user, isLoggedIn } = useAuth();
    const { addToast } = useToast();
    const [slots, setSlots] = useState<NotificationDeliverySlot[]>([]);
    const [scopePreferences, setScopePreferences] = useState<NotificationScopePreference[]>([]);
    const [scopeOptionsByType, setScopeOptionsByType] = useState<
        Partial<Record<NotificationScopeType, ProfileNotificationScopeOption[]>>
    >({});
    const [globalForm, setGlobalForm] = useState<ProfileNotificationGlobalForm>(createInitialGlobalForm);
    const [scopeForm, setScopeForm] = useState<ProfileNotificationScopeForm>(createInitialScopeForm);
    const [isLoading, setIsLoading] = useState(false);
    const [isSaving, setIsSaving] = useState(false);
    const [scopeOptionsLoading, setScopeOptionsLoading] = useState(false);
    const userId = user?.id;

    const loadSettings = useCallback(async () => {
        if (!isLoggedIn || !userId) {
            setSlots([]);
            setScopePreferences([]);
            setScopeOptionsByType({});
            setGlobalForm(createInitialGlobalForm());
            setScopeForm(createInitialScopeForm());
            setScopeOptionsLoading(false);
            return;
        }

        setIsLoading(true);

        try {
            const [gridResponse, settingsResponse] = await Promise.all([
                notificationsApi.getDeliveryGrid(),
                notificationsApi.getSettings(userId),
            ]);
            const nextSlots = normalizeDeliveryGrid(gridResponse);
            const { globalSettings, scopePreferences: nextScopePreferences } = normalizeNotificationSettings(
                settingsResponse,
                userId,
            );
            const nextSlotId = resolveSlotId(
                nextSlots,
                globalSettings.delivery_slot_id,
                globalSettings.delivery_hour,
            );

            setSlots(nextSlots);
            setScopePreferences(nextScopePreferences);
            setGlobalForm({
                emailEnabled: globalSettings.email_enabled,
                timezone: globalSettings.timezone || getDefaultTimezone(),
                deliverySlotId: nextSlotId,
            });
            setScopeForm((prev) => {
                const selectedPreference = nextScopePreferences.find((preference) => (
                    preference.scope_type === prev.scopeType && preference.scope_id === prev.scopeId
                ));

                if (selectedPreference) {
                    return {
                        ...prev,
                        emailEnabled: selectedPreference.email_enabled,
                        deliverySlotId: resolveSlotId(
                            nextSlots,
                            selectedPreference.delivery_slot_id,
                            selectedPreference.delivery_hour,
                        ),
                    };
                }

                return {
                    ...prev,
                    deliverySlotId: prev.deliverySlotId || nextSlotId || nextSlots[0]?.id || '',
                };
            });
        } catch (error) {
            console.error('Не удалось загрузить настройки уведомлений', error);
            addToast('Не удалось загрузить настройки уведомлений', 'error');
        } finally {
            setIsLoading(false);
        }
    }, [addToast, isLoggedIn, userId]);

    const loadScopeOptions = useCallback(async (
        scopeType: NotificationScopeType,
        showLoader = false,
    ) => {
        if (!isLoggedIn || !userId) {
            return;
        }

        if (showLoader) {
            setScopeOptionsLoading(true);
        }

        try {
            const options = await notificationScopeOptionsApi.getOptions(scopeType);

            setScopeOptionsByType((prev) => ({
                ...prev,
                [scopeType]: options,
            }));
        } catch (error) {
            console.error('Не удалось загрузить объекты для правила уведомлений', error);

            setScopeOptionsByType((prev) => ({
                ...prev,
                [scopeType]: [],
            }));

            if (showLoader) {
                addToast('Не удалось загрузить объекты для правила уведомлений', 'error');
            }
        } finally {
            if (showLoader) {
                setScopeOptionsLoading(false);
            }
        }
    }, [addToast, isLoggedIn, userId]);

    useEffect(() => {
        void loadSettings();
    }, [loadSettings]);

    useEffect(() => {
        if (!isLoggedIn || !userId || scopeOptionsByType[scopeForm.scopeType]) {
            return;
        }

        void loadScopeOptions(scopeForm.scopeType, true);
    }, [isLoggedIn, loadScopeOptions, scopeForm.scopeType, scopeOptionsByType, userId]);

    useEffect(() => {
        if (!isLoggedIn || !userId || scopePreferences.length === 0) {
            return;
        }

        const missingScopeTypes = Array.from(
            new Set(scopePreferences.map((preference) => preference.scope_type)),
        ).filter((scopeType) => (
            scopeType !== scopeForm.scopeType && !scopeOptionsByType[scopeType]
        ));

        missingScopeTypes.forEach((scopeType) => {
            void loadScopeOptions(scopeType, false);
        });
    }, [
        isLoggedIn,
        loadScopeOptions,
        scopeForm.scopeType,
        scopeOptionsByType,
        scopePreferences,
        userId,
    ]);

    const handleSaveGlobal = useCallback(async () => {
        if (!userId) {
            return;
        }

        const selectedSlot = getSelectedSlot(slots, globalForm.deliverySlotId);
        const selectedSlotIsFallback = isFallbackDeliverySlot(selectedSlot);
        setIsSaving(true);

        try {
            const saved = await notificationsApi.updateGlobal({
                user_id: userId,
                email_enabled: globalForm.emailEnabled,
                consent_granted: globalForm.emailEnabled,
                timezone: globalForm.timezone.trim() || getDefaultTimezone(),
                delivery_hour: selectedSlot?.hour ?? null,
                delivery_slot_id: selectedSlotIsFallback ? null : selectedSlot?.id ?? null,
            });
            const { globalSettings: savedGlobalSettings } = normalizeNotificationSettings(saved, userId);

            setGlobalForm({
                emailEnabled: savedGlobalSettings.email_enabled,
                timezone: savedGlobalSettings.timezone || globalForm.timezone || getDefaultTimezone(),
                deliverySlotId: resolveSlotId(
                    slots,
                    savedGlobalSettings.delivery_slot_id,
                    savedGlobalSettings.delivery_hour,
                ),
            });
            addToast('Настройки уведомлений сохранены', 'success');
        } catch (error) {
            console.error('Не удалось сохранить настройки уведомлений', error);
            addToast('Не удалось сохранить настройки уведомлений', 'error');
        } finally {
            setIsSaving(false);
        }
    }, [addToast, globalForm, slots, userId]);

    /**
     * Возвращает значения формы для уже сохраненного индивидуального правила.
     * @param scopeType - Тип сущности
     * @param scopeId - Идентификатор сущности
     * @returns Поля формы или `null`, если правило еще не сохранено
     */
    const getScopePreferencePatch = useCallback((
        scopeType: NotificationScopeType,
        scopeId: string,
    ): Pick<ProfileNotificationScopeForm, 'emailEnabled' | 'deliverySlotId'> | null => {
        const preference = scopePreferences.find((item) => (
            item.scope_type === scopeType && item.scope_id === scopeId
        ));

        if (!preference) {
            return null;
        }

        return {
            emailEnabled: preference.email_enabled,
            deliverySlotId: resolveSlotId(slots, preference.delivery_slot_id, preference.delivery_hour),
        };
    }, [scopePreferences, slots]);

    const handleSaveScope = useCallback(async () => {
        if (!userId) {
            return;
        }

        const trimmedScopeId = scopeForm.scopeId.trim();

        if (!trimmedScopeId) {
            addToast('Выберите объект для правила уведомлений', 'error');
            return;
        }

        const selectedSlot = getSelectedSlot(slots, scopeForm.deliverySlotId);
        const selectedSlotIsFallback = isFallbackDeliverySlot(selectedSlot);
        setIsSaving(true);

        try {
            const saved = await notificationsApi.updateScope(scopeForm.scopeType, trimmedScopeId, {
                user_id: userId,
                email_enabled: scopeForm.emailEnabled,
                delivery_hour: selectedSlot?.hour ?? null,
                delivery_slot_id: selectedSlotIsFallback ? null : selectedSlot?.id ?? null,
            });
            const normalizedPreference: NotificationScopePreference = {
                ...saved,
                user_id: saved.user_id || userId,
                scope_type: saved.scope_type || scopeForm.scopeType,
                scope_id: saved.scope_id || trimmedScopeId,
            };

            setScopePreferences((prev) => [
                normalizedPreference,
                ...prev.filter((preference) => (
                    preference.scope_type !== normalizedPreference.scope_type
                    || preference.scope_id !== normalizedPreference.scope_id
                )),
            ]);
            setScopeForm((prev) => ({
                ...prev,
                scopeId: trimmedScopeId,
                emailEnabled: normalizedPreference.email_enabled,
                deliverySlotId: resolveSlotId(
                    slots,
                    normalizedPreference.delivery_slot_id,
                    normalizedPreference.delivery_hour,
                ),
            }));
            addToast('Индивидуальное правило уведомлений сохранено', 'success');
        } catch (error) {
            console.error('Не удалось сохранить индивидуальное правило уведомлений', error);
            addToast('Не удалось сохранить индивидуальное правило уведомлений', 'error');
        } finally {
            setIsSaving(false);
        }
    }, [addToast, scopeForm, slots, userId]);

    /**
     * Удаляет индивидуальное правило уведомлений и обновляет локальный список.
     * @param scopeType - Тип сущности
     * @param scopeId - Идентификатор сущности
     */
    const handleDeleteScope = useCallback(async (
        scopeType: NotificationScopeType,
        scopeId: string,
    ) => {
        if (!userId) {
            return;
        }

        setIsSaving(true);

        try {
            await notificationsApi.deleteScope(scopeType, scopeId, userId);
            setScopePreferences((prev) => prev.filter((preference) => (
                preference.scope_type !== scopeType || preference.scope_id !== scopeId
            )));
            setScopeForm((prev) => (
                prev.scopeType === scopeType && prev.scopeId === scopeId
                    ? {
                        ...prev,
                        scopeId: '',
                        deliverySlotId: prev.deliverySlotId || globalForm.deliverySlotId || slots[0]?.id || '',
                    }
                    : prev
            ));
            addToast('Индивидуальное правило уведомлений удалено', 'success');
        } catch (error) {
            console.error('Не удалось удалить индивидуальное правило уведомлений', error);
            addToast('Не удалось удалить индивидуальное правило уведомлений', 'error');
        } finally {
            setIsSaving(false);
        }
    }, [addToast, globalForm.deliverySlotId, slots, userId]);

    const scopeOptions = scopeOptionsByType[scopeForm.scopeType] ?? EMPTY_SCOPE_OPTIONS;
    const scopeOptionLookup = useMemo(() => {
        const lookup: Record<string, ProfileNotificationScopeOption> = {};

        Object.values(scopeOptionsByType).forEach((options) => {
            options?.forEach((option) => {
                lookup[`${option.scopeType}:${option.id}`] = option;
            });
        });

        return lookup;
    }, [scopeOptionsByType]);

    return useMemo(() => ({
        slots,
        scopePreferences,
        scopeOptions,
        scopeOptionLookup,
        globalForm,
        scopeForm,
        isLoading,
        isSaving,
        scopeOptionsLoading,
        onGlobalEmailChange: (value: boolean) => setGlobalForm((prev) => ({ ...prev, emailEnabled: value })),
        onGlobalTimezoneChange: (value: string) => setGlobalForm((prev) => ({ ...prev, timezone: value })),
        onGlobalSlotChange: (value: string) => setGlobalForm((prev) => ({ ...prev, deliverySlotId: value })),
        onSaveGlobal: handleSaveGlobal,
        onScopeTypeChange: (value: NotificationScopeType) => {
            if (!scopeOptionsByType[value]) {
                setScopeOptionsLoading(true);
            }

            setScopeForm((prev) => ({
                ...prev,
                scopeType: value,
                scopeId: '',
            }));
        },
        onScopeIdChange: (value: string) => setScopeForm((prev) => {
            const savedPatch = getScopePreferencePatch(prev.scopeType, value);

            return savedPatch
                ? { ...prev, scopeId: value, ...savedPatch }
                : { ...prev, scopeId: value };
        }),
        onScopeEmailChange: (value: boolean) => setScopeForm((prev) => ({ ...prev, emailEnabled: value })),
        onScopeSlotChange: (value: string) => setScopeForm((prev) => ({ ...prev, deliverySlotId: value })),
        onSaveScope: handleSaveScope,
        onDeleteScope: handleDeleteScope,
        onRefresh: loadSettings,
    }), [
        getScopePreferencePatch,
        globalForm,
        handleDeleteScope,
        handleSaveGlobal,
        handleSaveScope,
        isLoading,
        isSaving,
        loadSettings,
        scopeForm,
        scopeOptionLookup,
        scopeOptions,
        scopeOptionsByType,
        scopeOptionsLoading,
        scopePreferences,
        slots,
    ]);
};
