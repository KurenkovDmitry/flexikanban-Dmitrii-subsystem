/**
 * @module ViewsProjects
 * @description Компонент представления страницы проектов со списками, drag-and-drop и локальными модалками.
 */

import { useState } from 'react';
import { useIsPresent } from 'framer-motion';
import { Alert, Container, Grid, Typography } from '@mui/material';
import {
    DndContext,
    DragOverlay,
    DragStartEvent,
    closestCenter,
} from '@dnd-kit/core';
import {
    SortableContext,
    rectSortingStrategy,
} from '@dnd-kit/sortable';

import type { Project, ProjectSortOrder, ProjectsViewProps } from '../types/project';
import { PROJECTS_PAGE_TEXT } from '../constants/projects.constants';
import { CreateProjectModal } from '../components/CreateProjectModal';
import { EditProjectModal } from '../components/EditProjectModal';
import { InviteMemberModal } from '../components/InviteMemberModal';
import { ProjectInfoModal } from '../components/ProjectInfoModal';
import { ProjectsFloatingFab } from '../components/projects-floating-fab';
import { ProjectsHeader } from '../components/projects-header';
import { ProjectsLoadingShell } from '../components/projects-loading-shell';
import { ProjectsSection } from '../components/projects-section';
import { ProjectsSortMenu } from '../components/projects-sort-menu';
import { SortableProjectItem } from './SortableProjectItem';
import { ProjectCard } from './ProjectCard';
import { DeleteConfirmationModal } from '../../../components/modals';
import { usePageTransition } from '../../../components/layouts/page-transition/usePageTransition';
import { useDelayedFlag } from '../../../hooks/useDelayedFlag';

import styles from './projects.module.scss';

/**
 * Компонент представления страницы проектов.
 * @param props - Подготовленная presenter-модель страницы проектов
 * @returns JSX-разметка страницы проектов
 */
export function ProjectsView({
    favoriteProjects,
    otherProjects,
    loading,
    error,
    searchQuery,
    setSearchQuery,
    openProject,
    sortOrder,
    handleSortChange,
    sensors,
    handleDragEnd,
    handleDelete,
    handleInvite,
    handleUpdateProject,
    handleCreateProject,
}: ProjectsViewProps) {
    const isRoutePresent = useIsPresent();
    const [createModalOpen, setCreateModalOpen] = useState(false);
    const [editProject, setEditProject] = useState<Project | null>(null);
    const [inviteProject, setInviteProject] = useState<Project | null>(null);
    const [infoProject, setInfoProject] = useState<Project | null>(null);
    const [deleteProject, setDeleteProject] = useState<Project | null>(null);
    const [sortMenuAnchor, setSortMenuAnchor] = useState<HTMLElement | null>(null);
    const [activeId, setActiveId] = useState<string | null>(null);
    const { isTransitionComplete } = usePageTransition();
    // Отложенный loading: на быстрой сети шелл не успевает появиться и не мигает при page-transition
    const showLoadingShell = useDelayedFlag(loading);

    /**
     * Определяет состояние анимации секции основных проектов.
     */
    const allProjectsAnimationState: 'pending' | 'animate' | 'animate-delayed' = isTransitionComplete
        ? favoriteProjects.length > 0
            ? 'animate-delayed'
            : 'animate'
        : 'pending';

    /**
     * Определяет, нужно ли рендерить плавающую кнопку поверх страницы.
     */
    const shouldRenderFloatingFab = isRoutePresent && isTransitionComplete;

    /**
     * Находит проект, который сейчас участвует в drag overlay.
     */
    const activeProject = activeId
        ? [...favoriteProjects, ...otherProjects].find((project) => project.id === activeId) ?? null
        : null;

    /**
     * Подготавливает заголовки проектов для автодополнения поля поиска.
     */
    const projectTitles = [...new Set([...favoriteProjects, ...otherProjects].map((project) => project.title))];

    /**
     * Запоминает идентификатор активного перетаскиваемого проекта.
     * @param event - Событие старта drag-and-drop
     */
    const handleDragStart = (event: DragStartEvent) => {
        setActiveId(event.active.id as string);
    };

    /**
     * Сбрасывает активный drag overlay без изменения порядка проектов.
     */
    const handleDragCancel = () => {
        setActiveId(null);
    };

    /**
     * Открывает меню сортировки от выбранного элемента-кнопки.
     * @param anchorElement - Элемент-якорь для меню сортировки
     */
    const handleSortButtonClick = (anchorElement: HTMLElement) => {
        setSortMenuAnchor(anchorElement);
    };

    /**
     * Применяет выбранный режим сортировки и закрывает меню.
     * @param nextSortOrder - Новый режим сортировки
     */
    const handleSortSelect = (nextSortOrder: ProjectSortOrder) => {
        handleSortChange(nextSortOrder);
        setSortMenuAnchor(null);
    };

    if (loading) {
        return showLoadingShell ? <ProjectsLoadingShell /> : null;
    }

    return (
        <>
            <Container maxWidth="md" className={styles.page}>
                <ProjectsHeader
                    projectTitles={projectTitles}
                    searchQuery={searchQuery}
                    sortOrder={sortOrder}
                    isTransitionComplete={isTransitionComplete}
                    onSearchQueryChange={setSearchQuery}
                    onSortButtonClick={handleSortButtonClick}
                />

                {error && (
                    <Alert
                        severity="error"
                        variant="standard"
                        className={`system-notification system-notification--error ${styles.errorAlert}`}
                    >
                        {error}
                    </Alert>
                )}
            </Container>

            <DndContext
                sensors={sensors}
                collisionDetection={closestCenter}
                onDragStart={handleDragStart}
                onDragEnd={(event) => {
                    setActiveId(null);
                    handleDragEnd(event);
                }}
                onDragCancel={handleDragCancel}
            >
                <Container maxWidth="md">
                    {favoriteProjects.length > 0 && (
                        <ProjectsSection
                            title={PROJECTS_PAGE_TEXT.favoritesSectionTitle}
                            count={favoriteProjects.length}
                            variant="favorites"
                            animationState={isTransitionComplete ? 'animate' : 'pending'}
                        >
                            <SortableContext
                                items={favoriteProjects.map((project) => project.id)}
                                strategy={rectSortingStrategy}
                            >
                                <Grid container spacing={3}>
                                    {favoriteProjects.map((project) => (
                                        <SortableProjectItem
                                            key={project.id}
                                            project={project}
                                            onOpen={openProject}
                                            onDelete={() => setDeleteProject(project)}
                                            onInvite={() => setInviteProject(project)}
                                            onInfo={setInfoProject}
                                            onEdit={setEditProject}
                                        />
                                    ))}
                                </Grid>
                            </SortableContext>
                        </ProjectsSection>
                    )}

                    <ProjectsSection
                        title={PROJECTS_PAGE_TEXT.mainSectionTitle}
                        count={otherProjects.length}
                        variant="all"
                        animationState={allProjectsAnimationState}
                    >
                        <SortableContext
                            items={otherProjects.map((project) => project.id)}
                            strategy={rectSortingStrategy}
                        >
                            <Grid container spacing={3}>
                                {otherProjects.map((project) => (
                                    <SortableProjectItem
                                        key={project.id}
                                        project={project}
                                        onOpen={openProject}
                                        onDelete={() => setDeleteProject(project)}
                                        onInvite={() => setInviteProject(project)}
                                        onInfo={setInfoProject}
                                        onEdit={setEditProject}
                                    />
                                ))}

                                {otherProjects.length === 0 && (
                                    <Grid item xs={12}>
                                        <Typography className={styles.emptyState}>
                                            {PROJECTS_PAGE_TEXT.emptyState}
                                        </Typography>
                                    </Grid>
                                )}
                            </Grid>
                        </SortableContext>
                    </ProjectsSection>
                </Container>

                <DragOverlay>
                    {activeProject ? (
                        <div className={styles.dragOverlay}>
                            <ProjectCard
                                project={activeProject}
                                onOpen={openProject}
                                onDelete={() => undefined}
                                onInvite={() => undefined}
                                onInfo={() => undefined}
                                onEdit={() => undefined}
                                isDragging
                            />
                        </div>
                    ) : null}
                </DragOverlay>
            </DndContext>

            <ProjectsFloatingFab
                visible={shouldRenderFloatingFab}
                onClick={() => setCreateModalOpen(true)}
            />

            <ProjectsSortMenu
                anchorElement={sortMenuAnchor}
                sortOrder={sortOrder}
                onClose={() => setSortMenuAnchor(null)}
                onSelect={handleSortSelect}
            />

            <CreateProjectModal
                open={createModalOpen}
                onClose={() => setCreateModalOpen(false)}
                onCreate={handleCreateProject}
            />
            <EditProjectModal
                open={Boolean(editProject)}
                onClose={() => setEditProject(null)}
                project={editProject}
                onSave={handleUpdateProject}
            />
            <InviteMemberModal
                open={Boolean(inviteProject)}
                onClose={() => setInviteProject(null)}
                onInvite={(email) => handleInvite(inviteProject!.id, email)}
                projectName={inviteProject?.title}
            />
            <ProjectInfoModal
                open={Boolean(infoProject)}
                onClose={() => setInfoProject(null)}
                project={infoProject}
            />
            <DeleteConfirmationModal
                open={Boolean(deleteProject)}
                onClose={() => setDeleteProject(null)}
                onConfirm={async () => {
                    if (deleteProject) {
                        await handleDelete(deleteProject.id);
                    }
                }}
                itemName={deleteProject?.title}
            />
        </>
    );
}
