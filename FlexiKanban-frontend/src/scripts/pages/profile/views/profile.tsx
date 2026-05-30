/**
 * @module ViewsProfile
 * @description Компонент представления страницы профиля и переключения ее вкладок.
 */

import { useRef } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import PersonIcon from '@mui/icons-material/Person';
import SecurityIcon from '@mui/icons-material/Security';
import SettingsIcon from '@mui/icons-material/Settings';
import { Tab, Tabs } from '@mui/material';

import { ProfileFormTab } from '../components/profile-form-tab';
import { ProfileSessionsTab } from '../components/profile-sessions-tab';
import { ProfileSettingsTab } from '../components/profile-settings-tab';
import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileTabId, ProfileViewProps } from '../types/profile';

import styles from './profile.module.scss';

/** Список идентификаторов вкладок для отрисовки мобильного индикатора. */
const MOBILE_TAB_INDICATOR_IDS: readonly ProfileTabId[] = [0, 1, 2];

/** Подписи вкладок для aria-атрибутов мобильного индикатора. */
const MOBILE_TAB_INDICATOR_LABELS: Record<ProfileTabId, string> = {
    0: PROFILE_PAGE_TEXT.tabs.profile,
    1: PROFILE_PAGE_TEXT.tabs.settings,
    2: PROFILE_PAGE_TEXT.tabs.sessions,
};

/** Варианты анимации смены вкладки: fade и легкий сдвиг по Y. */
const tabSlideVariants = {
    enter: { opacity: 0, y: 10 },
    center: {
        opacity: 1,
        y: 0,
        transition: { duration: 0.25, ease: [0.25, 0.46, 0.45, 0.94] as const },
    },
    exit: {
        opacity: 0,
        y: -6,
        transition: { duration: 0.15 },
    },
};

/**
 * Отрисовывает страницу профиля с тремя вкладками и анимированным переключением между ними.
 * @param props - Данные профиля, список сессий и обработчики действий страницы
 * @returns JSX-элемент страницы профиля
 */
export const ProfileView = ({
    formData,
    displayAvatarUrl,
    selectedAvatarPreviewUrl,
    avatarFile,
    isLoading,
    fieldErrors,
    activeTab,
    sessions,
    sessionsLoading,
    terminatingSessionId,
    optimizedBackground,
    notificationSettings,
    onChange,
    onToggle,
    onFileChange,
    onClearSelectedAvatarFile,
    onSubmit,
    onRemoveAvatar,
    onTabChange,
    onToggleOptimizedBackground,
    onTerminateSession,
}: ProfileViewProps) => {
    /** Количество вкладок, используемое в swipe-навигации. */
    const tabCount = 3;
    /** Координата X начала касания. */
    const touchStartX = useRef(0);
    /** Координата Y начала касания. */
    const touchStartY = useRef(0);

    /**
     * Запоминает стартовую точку касания.
     * @param event - Touch-событие начала касания
     */
    const handleTouchStart = (event: React.TouchEvent<HTMLDivElement>) => {
        touchStartX.current = event.touches[0].clientX;
        touchStartY.current = event.touches[0].clientY;
    };

    /**
     * Переключает вкладку свайпом, если жест выражен горизонтально.
     * @param event - Touch-событие завершения касания
     */
    const handleTouchEnd = (event: React.TouchEvent<HTMLDivElement>) => {
        const deltaX = event.changedTouches[0].clientX - touchStartX.current;
        const deltaY = event.changedTouches[0].clientY - touchStartY.current;
        const threshold = 50;

        if (Math.abs(deltaY) > Math.abs(deltaX) * 0.8) {
            return;
        }

        if (Math.abs(deltaX) < threshold) {
            return;
        }

        if (deltaX < 0 && activeTab < tabCount - 1) {
            onTabChange((activeTab + 1) as ProfileTabId);
            return;
        }

        if (deltaX > 0 && activeTab > 0) {
            onTabChange((activeTab - 1) as ProfileTabId);
        }
    };

    return (
        <div className={styles.page}>
            <div
                className={styles.card}
                onTouchStart={handleTouchStart}
                onTouchEnd={handleTouchEnd}
            >
                <div className={styles.header}>
                    <h1>{PROFILE_PAGE_TEXT.title}</h1>
                </div>

                <Tabs
                    value={activeTab}
                    onChange={(_, nextTab) => onTabChange(nextTab as ProfileTabId)}
                    className={styles.tabs}
                >
                    <Tab
                        icon={<PersonIcon fontSize="small" />}
                        iconPosition="start"
                        label={PROFILE_PAGE_TEXT.tabs.profile}
                        className={styles.tab}
                    />
                    <Tab
                        icon={<SettingsIcon fontSize="small" />}
                        iconPosition="start"
                        label={PROFILE_PAGE_TEXT.tabs.settings}
                        className={styles.tab}
                    />
                    <Tab
                        icon={<SecurityIcon fontSize="small" />}
                        iconPosition="start"
                        label={PROFILE_PAGE_TEXT.tabs.sessions}
                        className={styles.tab}
                    />
                </Tabs>

                <div
                    className={styles.mobileTabIndicator}
                    role="tablist"
                    aria-label={PROFILE_PAGE_TEXT.title}
                >
                    {MOBILE_TAB_INDICATOR_IDS.map((tabId) => {
                        const isActive = activeTab === tabId;

                        return (
                            <button
                                key={tabId}
                                type="button"
                                role="tab"
                                aria-selected={isActive}
                                aria-label={MOBILE_TAB_INDICATOR_LABELS[tabId]}
                                className={`${styles.mobileTabIndicator__dot} ${isActive ? styles['mobileTabIndicator__dot--active'] : ''}`}
                                onClick={() => onTabChange(tabId)}
                            />
                        );
                    })}
                </div>

                <div className={styles.tabsContent}>
                    <AnimatePresence mode="wait">
                        {activeTab === 0 && (
                            <motion.div
                                key="profile"
                                variants={tabSlideVariants}
                                initial="enter"
                                animate="center"
                                exit="exit"
                            >
                                <ProfileFormTab
                                    formData={formData}
                                    displayAvatarUrl={displayAvatarUrl}
                                    selectedAvatarPreviewUrl={selectedAvatarPreviewUrl}
                                    avatarFile={avatarFile}
                                    isLoading={isLoading}
                                    fieldErrors={fieldErrors}
                                    onChange={onChange}
                                    onToggle={onToggle}
                                    onFileChange={onFileChange}
                                    onClearSelectedAvatarFile={onClearSelectedAvatarFile}
                                    onSubmit={onSubmit}
                                    onRemoveAvatar={onRemoveAvatar}
                                />
                            </motion.div>
                        )}

                        {activeTab === 1 && (
                            <motion.div
                                key="settings"
                                variants={tabSlideVariants}
                                initial="enter"
                                animate="center"
                                exit="exit"
                            >
                                <ProfileSettingsTab
                                    optimizedBackground={optimizedBackground}
                                    notificationSettings={notificationSettings}
                                    onToggleOptimizedBackground={onToggleOptimizedBackground}
                                />
                            </motion.div>
                        )}

                        {activeTab === 2 && (
                            <motion.div
                                key="sessions"
                                variants={tabSlideVariants}
                                initial="enter"
                                animate="center"
                                exit="exit"
                            >
                                <ProfileSessionsTab
                                    sessions={sessions}
                                    sessionsLoading={sessionsLoading}
                                    terminatingSessionId={terminatingSessionId}
                                    onTerminateSession={onTerminateSession}
                                />
                            </motion.div>
                        )}
                    </AnimatePresence>
                </div>
            </div>
        </div>
    );
};
