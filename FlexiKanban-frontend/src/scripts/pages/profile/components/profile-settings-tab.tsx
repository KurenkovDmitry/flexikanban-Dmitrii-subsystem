/**
 * @module ProfileSettingsTab
 * @description Вкладка пользовательских настроек страницы профиля, включая настройки уведомлений.
 */

import {
    Button as MuiButton,
    CircularProgress,
    FormControlLabel,
    IconButton,
    MenuItem,
    Switch,
    TextField,
    Tooltip,
} from '@mui/material';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import NotificationsActiveIcon from '@mui/icons-material/NotificationsActive';
import TuneIcon from '@mui/icons-material/Tune';
import WallpaperIcon from '@mui/icons-material/Wallpaper';

import { INPUT_SX, SELECT_MENU_PROPS } from '../../../components/modals';
import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileNotificationScopeOption, ProfileSettingsTabProps } from '../types/profile';
import type {
    NotificationDeliverySlot,
    NotificationScopePreference,
    NotificationScopeType,
} from '../../../types/notifications';

import styles from './profile-settings-tab.module.scss';

const SCOPE_OPTIONS: Array<{ value: NotificationScopeType; label: string }> = [
    { value: 'project', label: 'Проект' },
    { value: 'board', label: 'Доска' },
    { value: 'column', label: 'Колонка' },
    { value: 'task', label: 'Задача' },
];

/** Подписи выбранного объекта для человекочитаемых настроек писем. */
const SCOPE_TARGET_LABELS: Record<NotificationScopeType, string> = {
    project: 'этого проекта',
    board: 'этой доски',
    column: 'этой колонки',
    task: 'этой задачи',
};

/** Вариант выбора часового пояса для уведомлений. */
interface TimezoneOption {
    /** Значение часового пояса, отправляемое в сервис уведомлений. */
    value: string;
    /** Человекочитаемая подпись в селекте. */
    label: string;
}

/** Базовый список часовых поясов для пользовательского выбора. */
const TIMEZONE_OPTIONS: TimezoneOption[] = [
    { value: 'Europe/Kaliningrad', label: 'Калининград (UTC+2)' },
    { value: 'Europe/Moscow', label: 'Москва (UTC+3)' },
    { value: 'Europe/Samara', label: 'Самара (UTC+4)' },
    { value: 'Asia/Yekaterinburg', label: 'Екатеринбург (UTC+5)' },
    { value: 'Asia/Omsk', label: 'Омск (UTC+6)' },
    { value: 'Asia/Krasnoyarsk', label: 'Красноярск (UTC+7)' },
    { value: 'Asia/Irkutsk', label: 'Иркутск (UTC+8)' },
    { value: 'Asia/Yakutsk', label: 'Якутск (UTC+9)' },
    { value: 'Asia/Vladivostok', label: 'Владивосток (UTC+10)' },
    { value: 'Asia/Magadan', label: 'Магадан (UTC+11)' },
    { value: 'Asia/Kamchatka', label: 'Камчатка (UTC+12)' },
    { value: 'UTC', label: 'UTC' },
];

/**
 * Форматирует временной слот доставки для элементов выбора.
 * @param slot - Временной слот доставки сервиса уведомлений
 * @returns Подпись времени доставки
 */
const formatSlotLabel = (slot: NotificationDeliverySlot): string => {
    if (slot.label) {
        return slot.label;
    }

    const hour = String(slot.hour).padStart(2, '0');
    const minute = String(slot.minute ?? 0).padStart(2, '0');

    return `${hour}:${minute}`;
};

/**
 * Возвращает список часовых поясов с текущим значением, если оно не входит в базовый набор.
 * @param currentTimezone - Сохраненный часовой пояс пользователя
 * @returns Варианты для селекта часового пояса
 */
const getTimezoneOptions = (currentTimezone: string): TimezoneOption[] => {
    if (!currentTimezone || TIMEZONE_OPTIONS.some((option) => option.value === currentTimezone)) {
        return TIMEZONE_OPTIONS;
    }

    return [
        { value: currentTimezone, label: currentTimezone },
        ...TIMEZONE_OPTIONS,
    ];
};

/**
 * Возвращает русскую подпись уровня индивидуального правила.
 * @param scopeType - Тип сущности уведомлений
 * @returns Подпись уровня
 */
const getScopeLabel = (scopeType: NotificationScopeType): string => (
    SCOPE_OPTIONS.find((option) => option.value === scopeType)?.label ?? 'Объект'
);

/**
 * Возвращает подпись объекта в родительном падеже для понятного тумблера писем.
 * @param scopeType - Тип сущности уведомлений
 * @returns Подпись выбранного объекта
 */
const getScopeTargetLabel = (scopeType: NotificationScopeType): string => (
    SCOPE_TARGET_LABELS[scopeType] ?? 'этого объекта'
);

/**
 * Возвращает текст выбранного объекта в закрытом селекте.
 * @param options - Доступные объекты текущего уровня
 * @param selectedId - Выбранный идентификатор объекта
 * @param loading - Загружается ли список объектов
 * @returns Подпись выбранного значения
 */
const getScopeSelectValueLabel = (
    options: ProfileNotificationScopeOption[],
    selectedId: string,
    loading: boolean,
): string => {
    if (loading) {
        return 'Загружаем список...';
    }

    if (options.length === 0) {
        return 'Нет доступных объектов';
    }

    if (!selectedId) {
        return 'Выберите объект';
    }

    return options.find((option) => option.id === selectedId)?.label ?? 'Выберите объект';
};

/**
 * Возвращает ключ справочника загруженных объектов для сохраненного правила.
 * @param preference - Сохраненное индивидуальное правило
 * @returns Ключ вида scope_type:scope_id
 */
const getScopeOptionLookupKey = (preference: NotificationScopePreference): string => (
    `${preference.scope_type}:${preference.scope_id}`
);

/**
 * Возвращает человекочитаемые подписи сохраненного индивидуального правила.
 * @param preference - Сохраненное индивидуальное правило
 * @param lookup - Справочник загруженных объектов
 * @returns Название объекта и подпись с иерархией
 */
const getScopePreferenceDisplay = (
    preference: NotificationScopePreference,
    lookup: Record<string, ProfileNotificationScopeOption>,
): { title: string; description: string } => {
    const option = lookup[getScopeOptionLookupKey(preference)];

    if (option) {
        return {
            title: option.label,
            description: option.description,
        };
    }

    return {
        title: getScopeLabel(preference.scope_type),
        description: 'Объект пока не найден в доступном списке',
    };
};

/**
 * Возвращает подпись времени для сохраненного индивидуального правила.
 * @param slots - Доступные временные слоты доставки
 * @param slotId - Идентификатор временного слота
 * @param deliveryHour - Час доставки
 * @returns Подпись времени или сохраненный час доставки
 */
const getStoredSlotLabel = (
    slots: NotificationDeliverySlot[],
    slotId?: string | null,
    deliveryHour?: number | null,
): string => {
    const slot = slots.find((item) => item.id === slotId);

    if (slot) {
        return formatSlotLabel(slot);
    }

    if (typeof deliveryHour === 'number') {
        return `${String(deliveryHour).padStart(2, '0')}:00`;
    }

    return 'Время не выбрано';
};

/**
 * Отрисовывает вкладку пользовательских настроек интерфейса и уведомлений.
 * @param props - Значения и обработчики настроек профиля
 * @returns JSX-элемент вкладки настроек
 */
export const ProfileSettingsTab = ({
    optimizedBackground,
    notificationSettings,
    onToggleOptimizedBackground,
}: ProfileSettingsTabProps) => {
    const {
        slots,
        scopePreferences,
        scopeOptions,
        scopeOptionLookup,
        globalForm,
        scopeForm,
        isLoading,
        isSaving,
        scopeOptionsLoading,
        onGlobalEmailChange,
        onGlobalTimezoneChange,
        onGlobalSlotChange,
        onSaveGlobal,
        onScopeTypeChange,
        onScopeIdChange,
        onScopeEmailChange,
        onScopeSlotChange,
        onSaveScope,
        onDeleteScope,
    } = notificationSettings;
    const notificationsDisabled = isLoading || slots.length === 0;
    const scopeSelectDisabled = isLoading || scopeOptionsLoading || scopeOptions.length === 0;
    const scopeSaveDisabled = isLoading || isSaving || scopeOptionsLoading || !scopeForm.scopeId;
    const timezoneOptions = getTimezoneOptions(globalForm.timezone);

    return (
        <div className={styles.container}>
            <section className={styles.section}>
                <p className={styles.title}>{PROFILE_PAGE_TEXT.appearanceTitle}</p>

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={optimizedBackground}
                            onChange={(_, checked) => onToggleOptimizedBackground(checked)}
                            className={styles.switch}
                        />
                    )}
                    label={(
                        <div className={styles.labelContent}>
                            <WallpaperIcon className={styles.icon} fontSize="small" />
                            <div className={styles.textContent}>
                                <p className={styles.labelTitle}>{PROFILE_PAGE_TEXT.optimizedBackgroundTitle}</p>
                                <p className={styles.labelDescription}>
                                    {PROFILE_PAGE_TEXT.optimizedBackgroundDescription}
                                </p>
                            </div>
                        </div>
                    )}
                />
            </section>

            <section className={styles.section}>
                <div className={styles.sectionHeader}>
                    <p className={styles.title}>Уведомления о задачах</p>
                    {isLoading && <CircularProgress size={16} className={styles.inlineLoader} />}
                </div>

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={globalForm.emailEnabled}
                            onChange={(_, checked) => onGlobalEmailChange(checked)}
                            className={styles.switch}
                            disabled={isLoading}
                        />
                    )}
                    label={(
                        <div className={styles.labelContent}>
                            <NotificationsActiveIcon className={styles.icon} fontSize="small" />
                            <div className={styles.textContent}>
                                <p className={styles.labelTitle}>Email-уведомления</p>
                                <p className={styles.labelDescription}>Письма о незакрытых и срочных задачах</p>
                            </div>
                        </div>
                    )}
                />

                <div className={styles.formGrid}>
                    <TextField
                        select
                        label="Часовой пояс"
                        value={globalForm.timezone}
                        onChange={(event) => onGlobalTimezoneChange(event.target.value)}
                        size="small"
                        className={styles.field}
                        disabled={isLoading}
                        sx={INPUT_SX}
                        SelectProps={{ MenuProps: SELECT_MENU_PROPS }}
                    >
                        {timezoneOptions.map((option) => (
                            <MenuItem key={option.value} value={option.value}>
                                {option.label}
                            </MenuItem>
                        ))}
                    </TextField>

                    <TextField
                        select
                        label="Время уведомлений"
                        value={globalForm.deliverySlotId}
                        onChange={(event) => onGlobalSlotChange(event.target.value)}
                        size="small"
                        className={styles.field}
                        disabled={notificationsDisabled}
                        sx={INPUT_SX}
                        SelectProps={{ MenuProps: SELECT_MENU_PROPS }}
                    >
                        {slots.map((slot) => (
                            <MenuItem key={slot.id} value={slot.id}>
                                {formatSlotLabel(slot)}
                            </MenuItem>
                        ))}
                    </TextField>
                </div>

                <div className={styles.actions}>
                    <MuiButton
                        variant="contained"
                        className={styles.actionButton}
                        disabled={isLoading || isSaving}
                        onClick={() => void onSaveGlobal()}
                    >
                        {isSaving ? <CircularProgress size={18} className={styles.buttonLoader} /> : 'Сохранить'}
                    </MuiButton>
                </div>
            </section>

            <section className={styles.section}>
                <div className={styles.sectionHeader}>
                    <p className={styles.title}>Индивидуальные правила</p>
                </div>

                <div className={styles.formGrid}>
                    <TextField
                        select
                        label="Уровень"
                        value={scopeForm.scopeType}
                        onChange={(event) => onScopeTypeChange(event.target.value as NotificationScopeType)}
                        size="small"
                        className={styles.field}
                        disabled={isLoading}
                        sx={INPUT_SX}
                        SelectProps={{ MenuProps: SELECT_MENU_PROPS }}
                    >
                        {SCOPE_OPTIONS.map((option) => (
                            <MenuItem key={option.value} value={option.value}>
                                {option.label}
                            </MenuItem>
                        ))}
                    </TextField>

                    <TextField
                        select
                        label={getScopeLabel(scopeForm.scopeType)}
                        value={scopeForm.scopeId}
                        onChange={(event) => onScopeIdChange(event.target.value)}
                        size="small"
                        className={styles.field}
                        disabled={scopeSelectDisabled}
                        sx={INPUT_SX}
                        InputLabelProps={{ shrink: true }}
                        SelectProps={{
                            MenuProps: SELECT_MENU_PROPS,
                            displayEmpty: true,
                            renderValue: (selected) => getScopeSelectValueLabel(
                                scopeOptions,
                                typeof selected === 'string' ? selected : '',
                                scopeOptionsLoading,
                            ),
                        }}
                    >
                        <MenuItem value="" disabled>
                            {getScopeSelectValueLabel(scopeOptions, '', scopeOptionsLoading)}
                        </MenuItem>
                        {scopeOptions.map((option) => (
                            <MenuItem key={option.id} value={option.id}>
                                <span className={styles.scopeOption}>
                                    <span className={styles.scopeOptionTitle}>{option.label}</span>
                                    <span className={styles.scopeOptionDescription}>{option.description}</span>
                                </span>
                            </MenuItem>
                        ))}
                    </TextField>

                    <TextField
                        select
                        label="Время уведомлений"
                        value={scopeForm.deliverySlotId}
                        onChange={(event) => onScopeSlotChange(event.target.value)}
                        size="small"
                        className={styles.field}
                        disabled={notificationsDisabled}
                        sx={INPUT_SX}
                        SelectProps={{ MenuProps: SELECT_MENU_PROPS }}
                    >
                        {slots.map((slot) => (
                            <MenuItem key={slot.id} value={slot.id}>
                                {formatSlotLabel(slot)}
                            </MenuItem>
                        ))}
                    </TextField>
                </div>

                <FormControlLabel
                    className={styles.switchRow}
                    control={(
                        <Switch
                            checked={scopeForm.emailEnabled}
                            onChange={(_, checked) => onScopeEmailChange(checked)}
                            className={styles.switch}
                            disabled={isLoading}
                        />
                    )}
                    label={(
                        <div className={styles.labelContent}>
                            <TuneIcon className={styles.icon} fontSize="small" />
                            <div className={styles.textContent}>
                                <p className={styles.labelTitle}>Письма для {getScopeTargetLabel(scopeForm.scopeType)}</p>
                                <p className={styles.labelDescription}>
                                    {scopeForm.emailEnabled ? 'Письма включены' : 'Письма выключены'}
                                </p>
                            </div>
                        </div>
                    )}
                />

                <div className={styles.actions}>
                    <MuiButton
                        variant="outlined"
                        className={styles.secondaryButton}
                        disabled={scopeSaveDisabled}
                        onClick={() => void onSaveScope()}
                    >
                        {isSaving ? <CircularProgress size={18} className={styles.buttonLoader} /> : 'Сохранить правило'}
                    </MuiButton>
                </div>

                {scopePreferences.length > 0 && (
                    <div className={styles.scopeList}>
                        {scopePreferences.map((preference) => {
                            const display = getScopePreferenceDisplay(preference, scopeOptionLookup);

                            return (
                                <div
                                    key={`${preference.scope_type}:${preference.scope_id}`}
                                    className={styles.scopeItem}
                                >
                                    <span className={styles.scopeIdentity}>
                                        <span className={styles.scopeName}>{display.title}</span>
                                        <span className={styles.scopeDescription}>{display.description}</span>
                                    </span>
                                    <span className={styles.scopeMeta}>
                                        {getStoredSlotLabel(slots, preference.delivery_slot_id, preference.delivery_hour)}
                                    </span>
                                    <span className={styles.scopeMeta}>
                                        {preference.email_enabled ? 'Письма включены' : 'Письма выключены'}
                                    </span>
                                    <Tooltip title="Удалить правило">
                                        <span>
                                            <IconButton
                                                type="button"
                                                size="small"
                                                className={styles.deleteScopeButton}
                                                disabled={isSaving}
                                                aria-label="Удалить индивидуальное правило уведомлений"
                                                onClick={() => void onDeleteScope(
                                                    preference.scope_type,
                                                    preference.scope_id,
                                                )}
                                            >
                                                <DeleteOutlineIcon fontSize="small" />
                                            </IconButton>
                                        </span>
                                    </Tooltip>
                                </div>
                            );
                        })}
                    </div>
                )}
            </section>
        </div>
    );
};
