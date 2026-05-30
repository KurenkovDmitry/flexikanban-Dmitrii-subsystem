/**
 * @module HooksUseprojectpage
 * @description Хук с логикой состояния и поведением соответствующей части приложения.
 */

import { startTransition, useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { useParams, useNavigate, useSearchParams } from 'react-router-dom';
import { DragEndEvent, useSensor, useSensors, PointerSensor, KeyboardSensor } from '@dnd-kit/core';
import { arrayMove, sortableKeyboardCoordinates } from '@dnd-kit/sortable';

import { PROJECT_PAGE_TEXT } from '../constants/project.constants';
import { Board, ProjectFile, Project, BoardPreviewData, ProjectPageSortOrder } from '../types/projectPage';
import { projectPageApi } from '../api/projectPageApi';
import { boardsApi } from '../../../api/boards';
import { useToast } from '../../../context/useToast';
import { useAuth } from '../../../context/useAuth';
import { useWebSocket } from '../../../hooks/useWebSocket';
import type { WSEvent } from '../../../types/wsEvents';

const getBoardPreviewCacheKey = (projectId: string, boardId: string): string => `${projectId}:${boardId}`;

const boardPreviewCache = new Map<string, BoardPreviewData>();

const getCachedBoardPreviews = (
    projectId: string,
    boards: { id: string }[],
): Record<string, BoardPreviewData> => {
    return Object.fromEntries(
        boards.flatMap((board) => {
            const cachedPreview = boardPreviewCache.get(getBoardPreviewCacheKey(projectId, board.id));
            return cachedPreview ? [[board.id, cachedPreview] as const] : [];
        }),
    );
};

/**
 * Сортирует список досок в соответствии с выбранным режимом.
 * @param boards - Исходный список досок
 * @param sortOrder - Выбранный режим сортировки
 * @returns Отсортированный список досок
 */
const sortBoards = (boards: Board[], sortOrder: ProjectPageSortOrder): Board[] => {
    if (sortOrder === 'none') {
        return boards;
    }

    return [...boards].sort((leftBoard, rightBoard) => {
        if (sortOrder === 'asc') {
            return leftBoard.title.localeCompare(rightBoard.title);
        }

        if (sortOrder === 'desc') {
            return rightBoard.title.localeCompare(leftBoard.title);
        }

        const leftPosition = leftBoard.position ?? 0;
        const rightPosition = rightBoard.position ?? 0;

        if (sortOrder === 'position-asc') {
            return leftPosition - rightPosition;
        }

        return rightPosition - leftPosition;
    });
};

/**
 * Presenter-хук страницы конкретного проекта.
 * Управляет списком досок, файлами проекта, фильтрацией, сортировкой и drag-and-drop.
 */
export const useProjectPagePresenter = () => {
    const { projectId } = useParams<{ projectId: string }>();
    const { addToast } = useToast();
    const { user } = useAuth();
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();

    const [boards, setBoards] = useState<Board[]>([]);
    const [files, setFiles] = useState<ProjectFile[]>([]);
    const [filesLoading, setFilesLoading] = useState(true);
    const [project, setProject] = useState<Project | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);
    const [searchQuery, setSearchQuery] = useState('');
    const [sortOrder, setSortOrder] = useState<ProjectPageSortOrder>('none');
    const [isCreateModalOpen, setIsCreateModalOpen] = useState(false);
    const [boardPreviews, setBoardPreviews] = useState<Record<string, BoardPreviewData>>({});

    const loadRequestIdRef = useRef(0);

    /**
     * Загружает превью досок в фоне.
     * Сначала гидратирует их из локального cache-map, чтобы повторный переход на проект
     * не начинался с пустых карточек, затем обновляет данные сетью.
     */
    const loadBoardPreviews = useCallback(async (
        currentProjectId: string,
        loadedBoards: { id: string }[],
        requestId: number,
    ) => {
        const cachedPreviews = getCachedBoardPreviews(currentProjectId, loadedBoards);

        startTransition(() => {
            if (requestId !== loadRequestIdRef.current) {
                return;
            }

            setBoardPreviews(cachedPreviews);
        });

        if (loadedBoards.length === 0) {
            return;
        }

        try {
            const previews = await projectPageApi.getBoardPreviews(currentProjectId, loadedBoards);

            Object.entries(previews).forEach(([boardId, preview]) => {
                boardPreviewCache.set(getBoardPreviewCacheKey(currentProjectId, boardId), preview);
            });

            startTransition(() => {
                if (requestId !== loadRequestIdRef.current) {
                    return;
                }

                setBoardPreviews(previews);
            });
        } catch (err) {
            console.error('[project] Ошибка загрузки превью досок', err);
        }
    }, []);

    /**
     * Загружает файлы проекта отдельным фоновым этапом.
     * Это не блокирует первый рендер основной части страницы.
     */
    const loadFiles = useCallback(async (id: string, requestId: number) => {
        setFilesLoading(true);

        try {
            const filesData = await projectPageApi.getFiles(id);

            if (requestId !== loadRequestIdRef.current) {
                return;
            }

            setFiles(filesData ?? []);
        } catch (err) {
            console.error('[project] Ошибка загрузки файлов проекта', err);
        } finally {
            if (requestId === loadRequestIdRef.current) {
                setFilesLoading(false);
            }
        }
    }, []);

    // ─── WebSocket: real-time обновления от других пользователей ───

    /** Перезагружает список досок и превью (без полного рефреша страницы) */
    const reloadBoards = useCallback(async () => {
        if (!projectId) return;

        try {
            const boardsData = await boardsApi.getAll(projectId);
            const loaded = Array.isArray(boardsData.boards) ? boardsData.boards : [];

            // Сортируем доски по полю position от бэкенда
            loaded.sort((a, b) => a.position - b.position);
            setBoards(loaded);
            void loadBoardPreviews(projectId, loaded, loadRequestIdRef.current);
        } catch (err) {
            console.error('[WS:project] Ошибка перезагрузки досок', err);
        }
    }, [loadBoardPreviews, projectId]);

    /** Перезагружает метаданные проекта */
    const reloadProject = useCallback(async () => {
        if (!projectId) return;
        try {
            const projectData = await projectPageApi.getProject(projectId);
            setProject(projectData);
        } catch (err) {
            console.error('[WS:project] Ошибка перезагрузки проекта', err);
        }
    }, [projectId]);

    /** Обработчик WS-событий для комнаты проекта */
    const handleWSEvent = useCallback((event: WSEvent) => {
        switch (event.type) {
            case 'project.updated':
            case 'project.avatar.updated':
            case 'project.avatar.deleted':
                void reloadProject();
                break;

            case 'project.deleted':
                addToast('Проект был удален другим участником', 'info');
                navigate('/projects');
                break;

            case 'board.created':
            case 'board.updated':
                void reloadBoards();
                break;

            case 'board.deleted':
                if (event.entity_id) {
                    setBoards(prev => prev.filter(b => b.id !== event.entity_id));
                }
                break;

            case 'board.reordered': {
                const ids = event.data?.board_ids as string[] | undefined;
                if (ids && Array.isArray(ids)) {
                    setBoards(prev => {
                        const map = new Map(prev.map(b => [b.id, b]));
                        const reordered = ids
                            .map(id => map.get(id))
                            .filter((b): b is Board => b !== undefined);
                        const remaining = prev.filter(b => !ids.includes(b.id));
                        return [...reordered, ...remaining];
                    });
                }
                break;
            }
        }
    }, [reloadProject, addToast, navigate, reloadBoards]);

    useWebSocket({
        scope: 'project',
        projectId: projectId || '',
        userId: user?.id,
        onEvent: handleWSEvent,
        disabled: !projectId || loading,
    });

    // Сенсоры DnD: порог 8px предотвращает случайное перетаскивание при клике
    const sensors = useSensors(
        useSensor(PointerSensor, {
            activationConstraint: {
                distance: 8,
            },
        }),
        useSensor(KeyboardSensor, {
            coordinateGetter: sortableKeyboardCoordinates,
        }),
    );

    /**
     * Загружает критические данные страницы.
     * Файлы и превью досок догружаются отдельно, чтобы основной UI появлялся быстрее.
     */
    const loadData = useCallback(async (id: string) => {
        const requestId = loadRequestIdRef.current + 1;
        loadRequestIdRef.current = requestId;

        try {
            setLoading(true);
            setError(null);
            setFiles([]);
            setFilesLoading(true);

            const [boardsData, projectData] = await Promise.all([
                boardsApi.getAll(id),
                projectPageApi.getProject(id),
            ]);

            if (requestId !== loadRequestIdRef.current) {
                return;
            }

            const loadedBoards = Array.isArray(boardsData.boards) ? boardsData.boards : [];
            loadedBoards.sort((a, b) => a.position - b.position);

            setBoards(loadedBoards);
            setProject(projectData);

            void loadBoardPreviews(id, loadedBoards, requestId);
            void loadFiles(id, requestId);
        } catch (err) {
            console.error(err);
            if (requestId === loadRequestIdRef.current) {
                setError('Не удалось загрузить данные проекта');
            }
        } finally {
            if (requestId === loadRequestIdRef.current) {
                setLoading(false);
            }
        }
    }, [loadBoardPreviews, loadFiles]);

    useEffect(() => {
        if (projectId) {
            void loadData(projectId);
        }
    }, [loadData, projectId]);

    useEffect(() => {
        document.title = PROJECT_PAGE_TEXT.documentTitle(project?.title, projectId);
    }, [project?.title, projectId]);

    const handleCreateBoard = async (boardData: Partial<Board>) => {
        if (!projectId) return;
        try {
            const newBoard = await boardsApi.create(projectId, boardData);
            setBoards(prev => [...prev, newBoard].sort((a, b) => a.position - b.position));
            setBoardPreviews(prev => ({
                ...prev,
                [newBoard.id]: { columns: [], tasks: [] },
            }));
            setError(null);
            addToast('Доска успешно создана', 'success');
        } catch (err) {
            console.error(err);
            setError('Не удалось создать доску');
            addToast('Не удалось создать доску', 'error');
            throw err;
        }
    };

    const handleDeleteBoard = async (boardId: string) => {
        if (!projectId) return;
        try {
            await boardsApi.delete(projectId, boardId);
            setBoards(prev => prev.filter(b => b.id !== boardId));
            addToast('Доска успешно удалена', 'success');
        } catch (err) {
            console.error(err);
            addToast('Не удалось удалить доску', 'error');
        }
    };

    const handleUpdateBoard = async (boardId: string, updates: Partial<Board>) => {
        if (!projectId) return;
        try {
            const updated = await boardsApi.update(projectId, boardId, updates);
            setBoards(prev => prev.map(b => b.id === boardId ? { ...b, ...updated } : b));
            addToast('Доска успешно обновлена', 'success');
        } catch (err) {
            console.error(err);
            addToast('Не удалось обновить доску', 'error');
            throw err;
        }
    };

    const handleReorderBoards = useCallback(async (event: DragEndEvent) => {
        const { active, over } = event;
        if (!over || active.id === over.id) return;
        if (sortOrder !== 'none') return;

        const oldIndex = boards.findIndex((board) => board.id === active.id);
        const newIndex = boards.findIndex((board) => board.id === over.id);

        if (oldIndex === -1 || newIndex === -1) {
            return;
        }

        const previousBoards = boards;
        const reorderedBoards = arrayMove(boards, oldIndex, newIndex).map((board, index) => ({
            ...board,
            position: index,
        }));

        setBoards(reorderedBoards);

        if (!projectId) {
            return;
        }

        try {
            await boardsApi.reorder(projectId, reorderedBoards.map((board) => board.id));
        } catch (err) {
            console.error('[project] Ошибка сохранения порядка досок', err);
            setBoards(previousBoards);
            addToast('Не удалось сохранить новый порядок досок', 'error');
        }
    }, [addToast, boards, projectId, sortOrder]);

    const handleUploadFile = useCallback(async (file: File) => {
        if (!projectId) return;
        try {
            const newFile = await projectPageApi.uploadFile(projectId, file);
            setFiles(prev => [...prev, newFile]);
        } catch (err) {
            console.error(err);
        }
    }, [projectId]);

    const handleDeleteFile = useCallback(async (fileId: string) => {
        if (!projectId) return;
        try {
            await projectPageApi.deleteFile(projectId, fileId);
            setFiles(prev => prev.filter(f => f.id !== fileId));
        } catch (err) {
            console.error(err);
        }
    }, [projectId]);

    /** Мемоизированный список досок с фильтрацией и сортировкой (пересчитывается только при изменении boards, searchQuery или sortOrder) */
    const processedBoards = useMemo(() => {
        const normalizedQuery = searchQuery.toLowerCase();
        const filteredBoards = boards.filter((board) => (
            board.title.toLowerCase().includes(normalizedQuery)
        ));

        return sortBoards(filteredBoards, sortOrder);
    }, [boards, searchQuery, sortOrder]);

    const handleDownloadFile = useCallback(async (fileId: string) => {
        try {
            await projectPageApi.downloadFile(fileId);
        } catch (err) {
            console.error('Ошибка скачивания файла', err);
            setError('Не удалось скачать файл');
        }
    }, []);

    const getBoardPreview = useCallback((boardId: string): BoardPreviewData | undefined => {
        return boardPreviews[boardId];
    }, [boardPreviews]);

    /**
     * Возвращает пользователя либо на исходную доску, либо на общий список проектов.
     */
    const handleGoBack = useCallback(() => {
        const parentProjectId = searchParams.get('parentProject');
        const parentBoardId = searchParams.get('parentBoard');

        if (parentProjectId && parentBoardId) {
            navigate(`/projects/${parentProjectId}/boards/${parentBoardId}`);
            return;
        }

        navigate('/projects');
    }, [navigate, searchParams]);

    /**
     * Открывает доску текущего проекта и, если проект был открыт из карточки задачи,
     * пробрасывает контекст родительской доски дальше в URL.
     * @param boardId - Идентификатор доски проекта
     */
    const handleOpenBoard = useCallback((boardId: string) => {
        if (!projectId) {
            return;
        }

        const parentProjectId = searchParams.get('parentProject');
        const parentBoardId = searchParams.get('parentBoard');

        if (parentProjectId && parentBoardId) {
            navigate(`/projects/${projectId}/boards/${boardId}?parentProject=${parentProjectId}&parentBoard=${parentBoardId}`);
            return;
        }

        navigate(`/projects/${projectId}/boards/${boardId}`);
    }, [navigate, projectId, searchParams]);

    return {
        boards: processedBoards,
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
        handleUploadFile,
        handleDeleteFile,
        handleDownloadFile,
        isCreateModalOpen,
        openCreateModal: () => setIsCreateModalOpen(true),
        closeCreateModal: () => setIsCreateModalOpen(false),
        handleGoBack,
        handleOpenBoard,
        handleCreateBoard,
        handleDeleteBoard,
        handleUpdateBoard,
        handleReorderBoards,
    };
};
