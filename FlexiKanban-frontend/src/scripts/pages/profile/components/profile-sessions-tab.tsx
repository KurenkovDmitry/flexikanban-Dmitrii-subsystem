/**
 * @module ProfileSessionsTab
 * @description Вкладка активных сессий страницы профиля.
 */

import { Chip, CircularProgress, Skeleton, Tooltip } from '@mui/material';
import ComputerIcon from '@mui/icons-material/Computer';
import LogoutIcon from '@mui/icons-material/Logout';
import PhoneAndroidIcon from '@mui/icons-material/PhoneAndroid';

import { PROFILE_PAGE_TEXT } from '../constants/profile.constants';
import type { ProfileSessionsTabProps } from '../types/profile';

import styles from './profile-sessions-tab.module.scss';

/**
 * Отрисовывает вкладку активных сессий пользователя.
 * @param props - Состояние списка сессий и обработчики действий
 * @returns JSX-элемент вкладки сессий
 */
export const ProfileSessionsTab = ({
    sessions,
    sessionsLoading,
    terminatingSessionId,
    onTerminateSession,
}: ProfileSessionsTabProps) => {
    return (
        <div className={styles.section}>
            <p className={styles.title}>{PROFILE_PAGE_TEXT.sessionsTitle}</p>

            {sessionsLoading ? (
                <div className={styles.skeletonList}>
                    {[0, 1, 2].map((item) => (
                        <Skeleton
                            key={item}
                            variant="rounded"
                            height={72}
                            className={styles.skeletonItem}
                        />
                    ))}
                </div>
            ) : sessions.length === 0 ? (
                <p className={styles.emptyState}>{PROFILE_PAGE_TEXT.sessionsEmptyLabel}</p>
            ) : (
                <div className={styles.list}>
                    {sessions.map((session) => {
                        const DeviceIcon = session.deviceType === 'mobile'
                            ? PhoneAndroidIcon
                            : ComputerIcon;

                        return (
                            <div
                                key={session.id}
                                className={`${styles.sessionCard} ${session.isCurrent ? styles.sessionCardCurrent : ''}`}
                            >
                                <div className={styles.sessionIcon}>
                                    <DeviceIcon fontSize="medium" />
                                </div>

                                <div className={styles.sessionInfo}>
                                    <div className={styles.sessionMeta}>
                                        <p className={styles.sessionClient}>{session.clientLabel}</p>
                                        {session.isCurrent && (
                                            <Chip
                                                label={PROFILE_PAGE_TEXT.currentSessionLabel}
                                                size="small"
                                                className={styles.currentChip}
                                            />
                                        )}
                                    </div>
                                    <p className={styles.sessionDate}>{session.lastUsedLabel}</p>
                                </div>

                                {!session.isCurrent && (
                                    <Tooltip title="Завершить сессию" disableInteractive>
                                        <span>
                                            <button
                                                type="button"
                                                className={styles.sessionTerminate}
                                                onClick={() => onTerminateSession(session.id)}
                                                disabled={terminatingSessionId === session.id}
                                            >
                                                {terminatingSessionId === session.id ? (
                                                    <CircularProgress size={16} className={styles.terminateSpinner} />
                                                ) : (
                                                    <LogoutIcon fontSize="small" />
                                                )}
                                            </button>
                                        </span>
                                    </Tooltip>
                                )}
                            </div>
                        );
                    })}
                </div>
            )}
        </div>
    );
};
