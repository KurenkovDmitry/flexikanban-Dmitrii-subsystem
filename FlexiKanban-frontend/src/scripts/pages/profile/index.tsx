/**
 * @module ProfileIndex
 * @description Точка входа страницы профиля и связывание presenter/view слоя.
 */

import { useState } from 'react';

import { useBackground } from '../../context/useBackground';
import { useNotificationSettings } from './hooks/useNotificationSettings';
import { useProfilePresenter } from './hooks/useProfile';
import { useSessionsPresenter } from './hooks/useSessions';
import type { ProfileTabId } from './types/profile';
import { ProfileView } from './views/profile';

/**
 * Собирает данные страницы профиля и передает их в view.
 * @returns JSX-элемент страницы профиля
 */
const Profile = () => {
    const [activeTab, setActiveTab] = useState<ProfileTabId>(0);
    const profileProps = useProfilePresenter();
    const notificationSettings = useNotificationSettings();
    const { optimizedBackground, setOptimizedBackground } = useBackground();
    const {
        sessions,
        isLoading: sessionsLoading,
        terminatingId,
        handleTerminateSession,
    } = useSessionsPresenter();

    return (
        <ProfileView
            {...profileProps}
            activeTab={activeTab}
            onTabChange={setActiveTab}
            optimizedBackground={optimizedBackground}
            notificationSettings={notificationSettings}
            onToggleOptimizedBackground={setOptimizedBackground}
            sessions={sessions}
            sessionsLoading={sessionsLoading}
            terminatingSessionId={terminatingId}
            onTerminateSession={handleTerminateSession}
        />
    );
};

export default Profile;
