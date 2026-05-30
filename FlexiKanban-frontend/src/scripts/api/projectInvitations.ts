/**
 * @module ApiProjectInvitations
 * @description Каноничный API-модуль для сценариев приглашения в проект.
 */

import type { Project } from '../types/project';
import { apiClient } from './apiClient';

/**
 * Модуль API projectInvitationsApi.
 */
export const projectInvitationsApi = {
    invite: async (projectId: string, email: string): Promise<void> => {
        await apiClient.post(`/projects/${projectId}/invitations`, {
            email,
            access_rights: {},
        });
    },

    confirm: async (token: string): Promise<Project> => {
        const response = await apiClient.post<Project>(`/projects/invitations/confirm`, { token });
        return response.data;
    },
};
