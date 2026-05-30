/**
 * @module HooksUseProjectInvitation
 * @description Хук с логикой страницы приглашения в проект.
 */

import { useEffect, useMemo, useRef, useState } from 'react';
import { AxiosError } from 'axios';
import { useNavigate, useSearchParams } from 'react-router-dom';

import { projectInvitationsApi } from '../../../api/projectInvitations';
import { useAuth } from '../../../context/useAuth';
import {
    PROJECT_INVITATION_ERROR_MESSAGES,
    PROJECT_INVITATION_PAGE_CONTENT,
} from '../constants/project-invitation.constants';
import type { ProjectInvitationStatus, ProjectInvitationViewProps } from '../types/project-invitation';

/**
 * Формирует путь возврата к сценарию приглашения после входа.
 * @param token - Токен приглашения
 * @returns Путь возврата к текущему приглашению
 */
const getInvitationRedirectPath = (token: string) =>
    token ? `/invite?token=${encodeURIComponent(token)}` : '/invite';

/**
 * Преобразует ошибку подтверждения приглашения в текст, подходящий для UI.
 * @param error - Ошибка запроса подтверждения приглашения
 * @returns Человекочитаемое сообщение об ошибке
 */
const getInvitationErrorMessage = (error: unknown): string => {
    if (error instanceof AxiosError) {
        if (error.response?.status === 401) {
            return PROJECT_INVITATION_ERROR_MESSAGES.unauthorized;
        }

        if (error.response?.status === 403) {
            return PROJECT_INVITATION_ERROR_MESSAGES.forbidden;
        }

        if (error.response?.status === 404) {
            return PROJECT_INVITATION_ERROR_MESSAGES.notFound;
        }

        if (error.response?.status === 409) {
            return PROJECT_INVITATION_ERROR_MESSAGES.alreadyConfirmed;
        }

        const payload = error.response?.data as { error?: string; message?: string } | undefined;
        return payload?.error || payload?.message || PROJECT_INVITATION_ERROR_MESSAGES.fallback;
    }

    return PROJECT_INVITATION_ERROR_MESSAGES.fallback;
};

/**
 * Presenter-хук страницы приглашения в проект.
 * Ожидает завершения инициализации AuthContext, показывает промежуточные статусы
 * и подтверждает приглашение только для авторизованного пользователя.
 */
export const useProjectInvitationPresenter = (): ProjectInvitationViewProps => {
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const { isLoggedIn, isLoading: isAuthLoading } = useAuth();
    const token = useMemo(() => searchParams.get('token')?.trim() ?? '', [searchParams]);
    const attemptRef = useRef<string>('');
    const [status, setStatus] = useState<ProjectInvitationStatus>('loading');
    const [errorMessage, setErrorMessage] = useState('');

    useEffect(() => {
        document.title = PROJECT_INVITATION_PAGE_CONTENT.documentTitle;
    }, []);

    useEffect(() => {
        if (!token) {
            setStatus('no-token');
            setErrorMessage('');
            attemptRef.current = '';
            return;
        }

        if (isAuthLoading) {
            setStatus('loading');
            return;
        }

        if (!isLoggedIn) {
            setStatus('auth-required');
            setErrorMessage('');
            attemptRef.current = '';
            return;
        }

        if (attemptRef.current === token) {
            return;
        }

        let isCancelled = false;

        const confirmInvitation = async () => {
            attemptRef.current = token;
            setStatus('loading');
            setErrorMessage('');

            try {
                const project = await projectInvitationsApi.confirm(token);

                if (isCancelled) {
                    return;
                }

                navigate('/projects', {
                    replace: true,
                    state: {
                        message: `Вы присоединились к проекту "${project.title}".`,
                    },
                });
            } catch (error) {
                if (isCancelled) {
                    return;
                }

                // 409 — приглашение уже подтверждено, например предыдущим запросом при StrictMode.
                if (error instanceof AxiosError && error.response?.status === 409) {
                    navigate('/projects', {
                        replace: true,
                        state: { message: 'Вы уже присоединились к этому проекту.' },
                    });
                    return;
                }

                console.error('Не удалось подтвердить приглашение в проект', error);
                setErrorMessage(getInvitationErrorMessage(error));
                setStatus('error');
            }
        };

        void confirmInvitation();

        return () => {
            isCancelled = true;
            // Сбрасываем guard, чтобы повторный запуск эффекта при StrictMode мог корректно повторить запрос.
            attemptRef.current = '';
        };
    }, [isAuthLoading, isLoggedIn, navigate, token]);

    const fallbackActionLabel = isLoggedIn
        ? PROJECT_INVITATION_PAGE_CONTENT.fallbackProjectsActionLabel
        : PROJECT_INVITATION_PAGE_CONTENT.fallbackLoginActionLabel;

    const handleNavigateToLogin = () => {
        navigate('/login');
    };

    const handleNavigateToInvitationLogin = () => {
        navigate('/login', {
            state: {
                redirectTo: getInvitationRedirectPath(token),
            },
        });
    };

    const handleFallbackAction = () => {
        if (isLoggedIn) {
            navigate('/projects');
            return;
        }

        navigate('/login');
    };

    return {
        title: PROJECT_INVITATION_PAGE_CONTENT.title,
        eyebrowLabel: PROJECT_INVITATION_PAGE_CONTENT.eyebrowLabel,
        description: PROJECT_INVITATION_PAGE_CONTENT.description,
        status,
        loadingMessage: PROJECT_INVITATION_PAGE_CONTENT.loadingMessage,
        loadingNote: PROJECT_INVITATION_PAGE_CONTENT.loadingNote,
        authRequiredMessage: PROJECT_INVITATION_PAGE_CONTENT.authRequiredMessage,
        authRequiredPrimaryActionLabel: PROJECT_INVITATION_PAGE_CONTENT.authRequiredPrimaryActionLabel,
        authRequiredSecondaryActionLabel: PROJECT_INVITATION_PAGE_CONTENT.authRequiredSecondaryActionLabel,
        errorMessage: errorMessage || PROJECT_INVITATION_PAGE_CONTENT.genericErrorMessage,
        noTokenMessage: PROJECT_INVITATION_PAGE_CONTENT.noTokenMessage,
        fallbackActionLabel,
        onNavigateToLogin: handleNavigateToLogin,
        onNavigateToInvitationLogin: handleNavigateToInvitationLogin,
        onFallbackAction: handleFallbackAction,
    };
};
