/**
 * @module UseProjectOwnerProfile
 * @description Хук загрузки профиля владельца проекта для модалки информации о проекте.
 */

import { useEffect, useState } from 'react';

import { useAuth } from '../../../context/useAuth';
import type { Project, ProjectMemberProfile } from '../types/project';
import { projectsApi } from '../api/projects';

/** Параметры хука загрузки профиля владельца проекта. */
interface UseProjectOwnerProfileOptions {
    /** Флаг открытого состояния модалки. */
    open: boolean;
    /** Проект, для которого нужен профиль владельца. */
    project: Project | null;
}

/** Результат загрузки профиля владельца проекта. */
interface UseProjectOwnerProfileResult {
    /** Найденный профиль владельца. */
    ownerProfile: ProjectMemberProfile | null;
    /** Идет ли загрузка профиля владельца. */
    ownerLoading: boolean;
}

/**
 * Возвращает профиль владельца проекта, используя локальный контекст пользователя как быстрый путь.
 * @param options - Параметры открытой модалки и текущего проекта
 * @returns Профиль владельца и состояние загрузки
 */
export const useProjectOwnerProfile = ({
    open,
    project,
}: UseProjectOwnerProfileOptions): UseProjectOwnerProfileResult => {
    const { user: currentUser } = useAuth();
    const [ownerProfile, setOwnerProfile] = useState<ProjectMemberProfile | null>(null);
    const [ownerLoading, setOwnerLoading] = useState(false);

    useEffect(() => {
        let isActive = true;

        if (!open || !project?.id || !project.user_id) {
            setOwnerProfile(null);
            setOwnerLoading(false);
            return () => {
                isActive = false;
            };
        }

        if (currentUser && currentUser.id === project.user_id) {
            setOwnerProfile({
                user_id: currentUser.id,
                display_name: currentUser.name ?? currentUser.email,
                avatar_url: currentUser.avatarUrl,
            });
            setOwnerLoading(false);

            return () => {
                isActive = false;
            };
        }

        setOwnerLoading(true);

        void projectsApi.getProjectUser(project.id, project.user_id)
            .then((profile) => {
                if (isActive) {
                    setOwnerProfile(profile);
                }
            })
            .catch(() => {
                if (isActive) {
                    setOwnerProfile(null);
                }
            })
            .finally(() => {
                if (isActive) {
                    setOwnerLoading(false);
                }
            });

        return () => {
            isActive = false;
        };
    }, [open, project?.id, project?.user_id, currentUser]);

    return {
        ownerProfile,
        ownerLoading,
    };
};
