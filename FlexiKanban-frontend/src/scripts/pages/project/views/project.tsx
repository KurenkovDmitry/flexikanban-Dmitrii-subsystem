/**
 * @module ViewsProject
 * @description Компонент представления страницы проекта.
 */

import { useCallback, useMemo, useState } from 'react';
import { Alert } from '@mui/material';
import { useIsPresent } from 'framer-motion';

import { DeleteConfirmationModal } from '../../../components/modals';
import { ChatPanel } from '../../../components/chat/ChatPanel';
import { usePageTransition } from '../../../components/layouts/page-transition/usePageTransition';
import { useDelayedFlag } from '../../../hooks/useDelayedFlag';
import { PROJECT_CHAT_ENTRY_ENABLED, PROJECT_PAGE_TEXT } from '../constants/project.constants';
import { CreateBoardModal } from '../components/CreateBoardModal';
import { EditBoardModal } from '../components/EditBoardModal';
import { ProjectBoardsSection } from '../components/project-boards-section';
import { ProjectPageHeader } from '../components/project-page-header';
import { ProjectPageLoadingShell } from '../components/project-page-loading-shell';
import { ProjectPageSortMenu } from '../components/project-page-sort-menu';
import { ProjectPageViewProps, Board, ProjectPageSortOrder } from '../types/projectPage';

import { ProjectFilesWidget } from './ProjectFilesWidget';

import styles from './project.module.scss';

/**
 * Компонент ProjectPageView.
 * @param props - Свойства представления страницы проекта
 * @returns JSX-разметка страницы проекта
 */
export const ProjectPageView = ({
    boards,
    getBoardPreview,
    files,
    filesLoading,
    project,
    loading,
    error,
    searchQuery,
    setSearchQuery,
    sortOrder,
    setSortOrder,
    sensors,
    projectId,
    handleReorderBoards,
    handleDeleteBoard,
    handleUpdateBoard,
    handleUploadFile,
    handleDeleteFile,
    handleDownloadFile,
    handleCreateBoard,
    isCreateModalOpen,
    openCreateModal,
    closeCreateModal,
    handleGoBack,
    handleOpenBoard,
}: ProjectPageViewProps) => {
    const isRoutePresent = useIsPresent();
    const { isTransitionComplete } = usePageTransition();
    const shouldRenderFloatingChat = isRoutePresent && isTransitionComplete;
    // Отложенный loading: на быстрой сети шелл не успевает появиться и не мигает при page-transition
    const showLoadingShell = useDelayedFlag(loading);
    const [sortMenuAnchor, setSortMenuAnchor] = useState<null | HTMLElement>(null);
    const [deleteBoard, setDeleteBoard] = useState<Board | null>(null);
    const [editBoard, setEditBoard] = useState<Board | null>(null);

    const boardTitleOptions = useMemo(
        () => [...new Set(boards.map((board) => board.title))],
        [boards],
    );

    const pageTitle = useMemo(
        () => PROJECT_PAGE_TEXT.title(project?.title, projectId),
        [project?.title, projectId],
    );

    const handleSortButtonClick = useCallback((anchorElement: HTMLElement) => {
        setSortMenuAnchor(anchorElement);
    }, []);

    const handleCloseSortMenu = useCallback(() => {
        setSortMenuAnchor(null);
    }, []);

    const handleSortSelect = useCallback((order: ProjectPageSortOrder) => {
        setSortOrder(order);
        setSortMenuAnchor(null);
    }, [setSortOrder]);

    const handleRequestDeleteBoard = useCallback((board: Board) => {
        setDeleteBoard(board);
    }, []);

    const handleRequestEditBoard = useCallback((board: Board) => {
        setEditBoard(board);
    }, []);

    if (loading) {
        return showLoadingShell ? <ProjectPageLoadingShell /> : null;
    }

    return (
        <div className={styles.page}>
            <ProjectPageHeader
                title={pageTitle}
                boardTitleOptions={boardTitleOptions}
                searchQuery={searchQuery}
                sortOrder={sortOrder}
                isTransitionComplete={isTransitionComplete}
                onGoBack={handleGoBack}
                onSearchQueryChange={setSearchQuery}
                onSortButtonClick={handleSortButtonClick}
            />

            {error && (
                <Alert
                    severity="error"
                    variant="standard"
                    className={`system-notification system-notification--error ${styles.errorNotice}`}
                >
                    {error}
                </Alert>
            )}

            <div className={styles.content}>
                <ProjectBoardsSection
                    boards={boards}
                    getBoardPreview={getBoardPreview}
                    sensors={sensors}
                    isTransitionComplete={isTransitionComplete}
                    onReorderBoards={handleReorderBoards}
                    onOpenCreateModal={openCreateModal}
                    onRequestDeleteBoard={handleRequestDeleteBoard}
                    onRequestEditBoard={handleRequestEditBoard}
                    onOpenBoard={handleOpenBoard}
                />

                <div className={`${styles.filesSection} ${isTransitionComplete ? styles.filesSectionAnimate : styles.filesSectionPending}`}>
                    <ProjectFilesWidget
                        files={files}
                        loading={filesLoading}
                        onUpload={handleUploadFile}
                        onDelete={handleDeleteFile}
                        onDownload={handleDownloadFile}
                    />
                </div>
            </div>

            {projectId && PROJECT_CHAT_ENTRY_ENABLED && shouldRenderFloatingChat && (
                <ChatPanel
                    chatType="project"
                    chatId={projectId}
                    projectId={projectId}
                    title={PROJECT_PAGE_TEXT.chatTitle}
                />
            )}

            <CreateBoardModal
                open={isCreateModalOpen}
                onClose={closeCreateModal}
                onCreate={handleCreateBoard}
                projectId={projectId}
            />

            <EditBoardModal
                open={Boolean(editBoard)}
                onClose={() => setEditBoard(null)}
                board={editBoard}
                onSave={handleUpdateBoard}
            />

            <DeleteConfirmationModal
                open={Boolean(deleteBoard)}
                onClose={() => setDeleteBoard(null)}
                onConfirm={async () => {
                    if (deleteBoard) {
                        await handleDeleteBoard(deleteBoard.id);
                    }
                }}
                itemName={deleteBoard?.title}
            />

            <ProjectPageSortMenu
                anchorElement={sortMenuAnchor}
                sortOrder={sortOrder}
                onClose={handleCloseSortMenu}
                onSelect={handleSortSelect}
            />
        </div>
    );
};
