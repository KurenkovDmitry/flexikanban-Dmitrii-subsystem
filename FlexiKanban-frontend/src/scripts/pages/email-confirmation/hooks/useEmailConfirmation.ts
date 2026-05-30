/**
 * @module HooksUseemailconfirmation
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';

import { authApi } from '../../../api/auth';
import { EMAIL_CONFIRMATION_PAGE_CONTENT } from '../constants/email-confirmation.constants';
import type { ConfirmationStatus, EmailConfirmationViewProps } from '../types/email-confirmation';

/**
 * Presenter-хук страницы подтверждения email.
 */
export const useEmailConfirmationPresenter = (): EmailConfirmationViewProps => {
    const [status, setStatus] = useState<ConfirmationStatus>('loading');
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const token = searchParams.get('token');

    useEffect(() => {
        document.title = EMAIL_CONFIRMATION_PAGE_CONTENT.documentTitle;
    }, []);

    useEffect(() => {
        if (!token) {
            setStatus('no-token');
            return;
        }

        let isActive = true;

        void authApi.confirmEmail(token)
            .then(() => {
                if (isActive) {
                    setStatus('success');
                }
            })
            .catch(() => {
                if (isActive) {
                    setStatus('error');
                }
            });

        return () => {
            isActive = false;
        };
    }, [token]);

    return {
        title: EMAIL_CONFIRMATION_PAGE_CONTENT.title,
        status,
        loadingMessage: EMAIL_CONFIRMATION_PAGE_CONTENT.loadingMessage,
        successMessage: EMAIL_CONFIRMATION_PAGE_CONTENT.successMessage,
        errorMessage: EMAIL_CONFIRMATION_PAGE_CONTENT.errorMessage,
        noTokenMessage: EMAIL_CONFIRMATION_PAGE_CONTENT.noTokenMessage,
        successActionLabel: EMAIL_CONFIRMATION_PAGE_CONTENT.successActionLabel,
        fallbackActionLabel: EMAIL_CONFIRMATION_PAGE_CONTENT.fallbackActionLabel,
        onNavigateToLogin: () => navigate('/login'),
    };
};
