/**
 * @module ApiProjects
 * @description Модуль API и сетевых контрактов соответствующей части приложения.
 */

import { apiClient } from '../../../api/apiClient';
import type { Project, ListProjectsResponse, CreateProjectPayload, ProjectMemberProfile } from '../../../types/project';

/**
 * Модуль API projectsApi.
 */
export const projectsApi = {
    getAll: async () => {
        const response = await apiClient.get<ListProjectsResponse>(`/projects`);
        return response.data;
    },

    delete: async (id: string) => {
        await apiClient.delete(`/projects/${id}`);
    },

    reorder: async (project_ids: string[]): Promise<void> => {
        await apiClient.put(`/projects/reorder`, { project_ids });
    },

    create: async (project: CreateProjectPayload): Promise<Project> => {
        const response = await apiClient.post<Project>(`/projects`, project);
        return response.data;
    },

    uploadAvatar: async (id: string, file: File): Promise<string> => {
        const formData = new FormData();
        formData.append('file', file);
        const response = await apiClient.post<{ avatar_url: string }>(`/projects/${id}/avatar`, formData, {
            headers: {
                'Content-Type': 'multipart/form-data'
            }
        });
        return response.data.avatar_url;
    },

    deleteAvatar: async (id: string): Promise<void> => {
        await apiClient.delete(`/projects/${id}/avatar`);
    },

    update: async (id: string, project: Partial<Project>): Promise<Project> => {
        const response = await apiClient.put<Project>(`/projects/${id}`, project);
        return response.data;
    },

    getProjectById: async (id: string): Promise<Project> => {
        const response = await apiClient.get<Project>(`/projects/${id}`);
        return response.data;
    },

    getProjectUser: async (projectId: string, userId: string): Promise<ProjectMemberProfile> => {
        const response = await apiClient.get<ProjectMemberProfile>(`/projects/${projectId}/users/${userId}`);
        return response.data;
    },

    downloadFile: async (fileId: string) => {
        const response = await apiClient.get(`/projects/files/${fileId}`, {
            responseType: 'blob'
        });
        return response.data;
    },
};
