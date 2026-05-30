/**
 * @module HeaderNotificationCenter
 * @description Центр notices в шапке приложения с badge непрочитанных уведомлений.
 */

import { useCallback, useEffect, useRef, useState } from 'react';
import type { MouseEvent as ReactMouseEvent } from 'react';
import NotificationsNoneRoundedIcon from '@mui/icons-material/NotificationsNoneRounded';
import RefreshRoundedIcon from '@mui/icons-material/RefreshRounded';
import { useNotifications } from '../../../../context/useNotifications';
import type { UserNotice } from '../../../../types/notifications';
import styles from './notification-center.module.scss';

const PANEL_OFFSET_PX = 10;
const VIEWPORT_PADDING_PX = 12;

/** Пропсы центра уведомлений в header. */
interface NotificationCenterProps {
    /** CSS-класс кнопки header, переданный из общего layout. */
    buttonClassName: string;
}

/** Координаты закрепленной панели уведомлений. */
interface NotificationPanelPosition {
    /** Отступ панели от верхней границы viewport. */
    top: number;
    /** Отступ панели от правой границы viewport. */
    right: number;
}

/**
 * Рассчитывает позицию панели один раз при открытии, чтобы scroll/refresh не двигали окно.
 * @param trigger - Кнопка, открывающая центр уведомлений
 * @returns Координаты панели во viewport
 */
const getPanelPosition = (trigger: HTMLButtonElement): NotificationPanelPosition => {
    const rect = trigger.getBoundingClientRect();

    return {
        top: rect.bottom + PANEL_OFFSET_PX,
        right: Math.max(VIEWPORT_PADDING_PX, window.innerWidth - rect.right),
    };
};

/**
 * Форматирует дату notice для компактного списка.
 * @param value - ISO-дата notice
 * @returns Локализованная дата
 */
const formatNoticeDate = (value: string): string => (
    new Date(value).toLocaleString('ru-RU', {
        dateStyle: 'short',
        timeStyle: 'short',
    })
);

/**
 * Возвращает текст статуса notice.
 * @param notice - Notice пользователя
 * @returns Подпись статуса
 */
const getNoticeStatusLabel = (notice: UserNotice): string => (
    notice.acknowledged_at ? 'Прочитано' : 'Новое'
);

/**
 * Отрисовывает центр уведомлений с popover-списком notices.
 * @param props - CSS-класс кнопки header
 * @returns JSX-элемент центра уведомлений
 */
export const NotificationCenter = ({ buttonClassName }: NotificationCenterProps) => {
    const { notices, unreadCount, isLoading, refreshNotices, ackNotice } = useNotifications();
    const [open, setOpen] = useState(false);
    const [panelPosition, setPanelPosition] = useState<NotificationPanelPosition | null>(null);
    const triggerRef = useRef<HTMLButtonElement | null>(null);
    const panelRef = useRef<HTMLDivElement | null>(null);

    const handleClose = useCallback(() => {
        setOpen(false);
        setPanelPosition(null);
    }, []);

    const handleTriggerClick = (event: ReactMouseEvent<HTMLButtonElement>) => {
        if (open) {
            handleClose();
            return;
        }

        triggerRef.current = event.currentTarget;
        setPanelPosition(getPanelPosition(event.currentTarget));
        setOpen(true);
    };

    useEffect(() => {
        if (!open) {
            return undefined;
        }

        const handleDocumentPointerDown = (event: MouseEvent | TouchEvent) => {
            const target = event.target;

            if (!(target instanceof Node)) {
                return;
            }

            if (panelRef.current?.contains(target) || triggerRef.current?.contains(target)) {
                return;
            }

            handleClose();
        };

        const handleDocumentKeyDown = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                handleClose();
            }
        };

        document.addEventListener('mousedown', handleDocumentPointerDown);
        document.addEventListener('touchstart', handleDocumentPointerDown);
        document.addEventListener('keydown', handleDocumentKeyDown);

        return () => {
            document.removeEventListener('mousedown', handleDocumentPointerDown);
            document.removeEventListener('touchstart', handleDocumentPointerDown);
            document.removeEventListener('keydown', handleDocumentKeyDown);
        };
    }, [handleClose, open]);

    return (
        <>
            <button
                ref={triggerRef}
                type="button"
                className={`${buttonClassName} ${styles.trigger}`}
                onClick={handleTriggerClick}
                aria-label={unreadCount > 0
                    ? `Открыть уведомления, ${unreadCount} непрочитано`
                    : 'Открыть уведомления'}
                aria-haspopup="dialog"
                aria-expanded={open}
            >
                <span className={styles.triggerIconBox} aria-hidden="true">
                    <NotificationsNoneRoundedIcon className={styles.triggerIcon} fontSize="small" />
                    {unreadCount > 0 && (
                        <span className={styles.badge}>
                            {unreadCount > 99 ? '99+' : unreadCount}
                        </span>
                    )}
                </span>
                <span className="header__text">Уведомления</span>
            </button>

            {open && panelPosition && (
                <div
                    ref={panelRef}
                    className={styles.panel}
                    style={{
                        top: `${panelPosition.top}px`,
                        right: `${panelPosition.right}px`,
                    }}
                    role="dialog"
                    aria-label="Центр уведомлений"
                >
                    <div className={styles.header}>
                        <div>
                            <p className={styles.title}>Уведомления</p>
                            <p className={styles.subtitle}>{unreadCount} непрочитано</p>
                        </div>

                        <button
                            type="button"
                            className={`${styles.refreshButton} ${isLoading ? styles['refreshButton--loading'] : ''}`}
                            onClick={() => void refreshNotices()}
                            disabled={isLoading}
                            aria-label="Обновить уведомления"
                        >
                            <RefreshRoundedIcon className={styles.refreshIcon} fontSize="small" />
                        </button>
                    </div>

                    <div className={styles.list}>
                        {isLoading && notices.length === 0 ? (
                            <div className={styles.state}>Загружаем уведомления...</div>
                        ) : notices.length === 0 ? (
                            <div className={styles.state}>Нет уведомлений</div>
                        ) : (
                            notices.map((notice) => {
                                const unread = !notice.acknowledged_at;

                                return (
                                    <button
                                        key={notice.id}
                                        type="button"
                                        className={`${styles.notice} ${unread ? styles['notice--unread'] : ''}`}
                                        onClick={() => {
                                            if (unread) {
                                                void ackNotice(notice.id);
                                            }
                                        }}
                                        disabled={!unread}
                                    >
                                        <span className={styles.noticeMain}>
                                            <span className={styles.noticeTitle}>{notice.title}</span>
                                            <span className={styles.noticeMessage}>{notice.message}</span>
                                            <span className={styles.noticeDate}>
                                                {formatNoticeDate(notice.created_at)}
                                            </span>
                                        </span>
                                        <span className={styles.status}>
                                            {getNoticeStatusLabel(notice)}
                                        </span>
                                    </button>
                                );
                            })
                        )}
                    </div>
                </div>
            )}
        </>
    );
};
