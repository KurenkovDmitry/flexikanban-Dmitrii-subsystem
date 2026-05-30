/**
 * @module ApiProjectpageapi
 * @description Модуль API и сетевых контрактов соответствующей части приложения.
 */

import { apiClient } from '../../../api/apiClient';
import { tasksApi } from '../../../api/tasks';
import { ProjectFile } from '../../../types/projectFile';
import type { Project } from '../../../types/project';
import { BoardPreviewData } from '../types/projectPage';
import { ListColumnsResponse } from '../../board/types/board';
import { downloadBlobFile } from '../utils/browser-file-download';

/**
 * Достаёт hex-цвет из backend-объекта, если он присутствует в ответе.
 * @param color - Неизвестное значение цвета из API
 * @returns Hex-цвет или `undefined`, если структура не подошла
 */
const extractHexColor = (color: unknown): string | undefined => {
    if (!color || typeof color !== 'object' || !('hex' in color)) {
        return undefined;
    }

    const { hex } = color as { hex?: unknown };
    return typeof hex === 'string' ? hex : undefined;
};

/**
 * API-слой страницы конкретного проекта.
 * Отвечает только за метаданные проекта, проектные файлы и агрегацию preview досок.
 */
export const projectPageApi = {
    // ─── Проект ───

    getProject: async (id: string): Promise<Project> => {
        const res = await apiClient.get<Project>(`/projects/${id}`);
        return res.data;
    },

    // ─── Файлы проекта ───

    getFiles: async (projectId: string): Promise<ProjectFile[]> => {
        const res = await apiClient.get<ProjectFile[]>(
            `/projects/${projectId}/files`
        );
        return res.data;
    },

    uploadFile: async (projectId: string, file: File): Promise<ProjectFile> => {
        const formData = new FormData();
        formData.append('file', file);
        const res = await apiClient.post<ProjectFile>(
            `/projects/${projectId}/files`,
            formData,
            { headers: { 'Content-Type': 'multipart/form-data' } }
        );
        return res.data;
    },

    downloadFile: async (fileId: string): Promise<void> => {
        const response = await apiClient.get(`/projects/files/${fileId}`, {
            responseType: 'blob',
        });

        downloadBlobFile(
            new Blob([response.data]),
            response.headers['content-disposition'],
        );
    },

    deleteFile: async (_projectId: string, fileId: string): Promise<void> => {
        await apiClient.delete(`/projects/files/${fileId}`);
    },

    // ─── Preview досок ───

    getBoardPreview: async (projectId: string, boardId: string): Promise<BoardPreviewData> => {
        const [colRes, taskRes] = await Promise.all([
            apiClient.get<ListColumnsResponse>(
                `/projects/${projectId}/boards/${boardId}/columns`
            ),
            tasksApi.searchTasks(projectId, boardId, { limit: 50 }),
        ]);

        return {
            columns: colRes.data.columns.map(c => ({
                id: c.id,
                title: c.title,
                color: extractHexColor(c.color),
            })),
            tasks: taskRes.tasks.map(t => ({
                id: t.id,
                column_id: t.column_id,
                title: t.title,
                color_indication: t.color_indication,
            })),
        };
    },

    /**
     * Загружает превью досок пачкой и возвращает готовую карту превью для единичного обновления UI.
     */
    getBoardPreviews: async (
        projectId: string,
        boards: { id: string }[],
    ): Promise<Record<string, BoardPreviewData>> => {
        const previews = await Promise.all(
            boards.map(async (board) => {
                try {
                    const preview = await projectPageApi.getBoardPreview(projectId, board.id);
                    return [board.id, preview] as const;
                } catch {
                    return [board.id, { columns: [], tasks: [] }] as const;
                }
            })
        );

        return Object.fromEntries(previews);
    },
};
