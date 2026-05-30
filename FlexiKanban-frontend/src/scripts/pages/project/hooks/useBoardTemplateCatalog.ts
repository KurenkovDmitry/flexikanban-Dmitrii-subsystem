/**
 * @module HooksUseboardtemplatecatalog
 * @description Хук для загрузки доступных шаблонов досок и рекомендаций по черновику
 * модального окна создания доски.
 */

import { useEffect, useRef, useState } from 'react';
import { boardsApi } from '../../../api/boards';
import type { BoardTemplate, RecommendedBoardTemplate } from '../../../types/board';

/** Параметры хука каталога шаблонов досок. */
interface UseBoardTemplateCatalogParams {
    /** Идентификатор текущего проекта. */
    projectId?: string;
    /** Флаг открытого модального окна. */
    open: boolean;
}

/** Возвращаемое значение хука каталога шаблонов досок. */
interface UseBoardTemplateCatalogResult {
    /** Список доступных шаблонов. */
    templates: BoardTemplate[];
    /** Флаг загрузки списка шаблонов. */
    templatesLoading: boolean;
    /** Текст ошибки загрузки списка шаблонов. */
    templatesError: string | null;
    /** Список рекомендованных шаблонов. */
    recommendedTemplates: RecommendedBoardTemplate[];
    /** Флаг загрузки рекомендаций. */
    recommendationsLoading: boolean;
    /** Текст ошибки загрузки рекомендаций. */
    recommendationsError: string | null;
    /** Явно запускает подбор рекомендаций по текущему черновику формы. */
    loadRecommendations: (draft: {
        /** Черновой заголовок доски. */
        title: string;
        /** Черновое описание доски. */
        comment: string;
        /** Явно введённый тип доски. */
        boardType: string;
    }) => Promise<void>;
}

/**
 * Преобразует пользовательский ввод в значение для backend-контракта.
 * @param value - Сырым текст поля формы
 * @returns Обрезанное значение или `undefined`, если поле пустое
 */
const normalizeOptionalDraftField = (value: string): string | undefined => {
    const trimmed = value.trim();
    return trimmed ? trimmed : undefined;
};

/**
 * Загружает доступные шаблоны досок и рекомендации для текущего черновика формы.
 * @param params - Параметры хука
 * @returns Состояние каталога шаблонов и рекомендаций
 */
export const useBoardTemplateCatalog = ({
    projectId,
    open,
}: UseBoardTemplateCatalogParams): UseBoardTemplateCatalogResult => {
    const [templates, setTemplates] = useState<BoardTemplate[]>([]);
    const [templatesLoading, setTemplatesLoading] = useState(false);
    const [templatesError, setTemplatesError] = useState<string | null>(null);
    const [recommendedTemplates, setRecommendedTemplates] = useState<RecommendedBoardTemplate[]>([]);
    const [recommendationsLoading, setRecommendationsLoading] = useState(false);
    const [recommendationsError, setRecommendationsError] = useState<string | null>(null);

    const templatesRequestIdRef = useRef(0);
    const recommendationsRequestIdRef = useRef(0);

    useEffect(() => {
        if (open) {
            return;
        }

        // Сбрасываем рекомендации между открытиями, чтобы не показывать подсказки от старого черновика.
        setRecommendedTemplates([]);
        setRecommendationsLoading(false);
        setRecommendationsError(null);
        setTemplatesError(null);
    }, [open]);

    useEffect(() => {
        if (!open || !projectId) {
            return;
        }

        const requestId = templatesRequestIdRef.current + 1;
        templatesRequestIdRef.current = requestId;
        setTemplatesLoading(true);
        setTemplatesError(null);

        void (async () => {
            try {
                const response = await boardsApi.listTemplates();

                // Защищаемся от гонки запросов при быстром повторном открытии модалки.
                if (requestId !== templatesRequestIdRef.current) {
                    return;
                }

                setTemplates(Array.isArray(response.templates) ? response.templates : []);
            } catch (error) {
                console.error('[project] Ошибка загрузки шаблонов досок', error);

                if (requestId !== templatesRequestIdRef.current) {
                    return;
                }

                setTemplates([]);
                setTemplatesError('Не удалось загрузить шаблоны досок');
            } finally {
                if (requestId === templatesRequestIdRef.current) {
                    setTemplatesLoading(false);
                }
            }
        })();
    }, [open, projectId]);

    /**
     * Явно запрашивает рекомендации у backend-сервиса по текущему состоянию черновика.
     * @param draft - Черновые поля формы создания доски
     */
    const loadRecommendations = async (draft: {
        title: string;
        comment: string;
        boardType: string;
    }) => {
        if (!open || !projectId) {
            return;
        }

        const requestId = recommendationsRequestIdRef.current + 1;
        recommendationsRequestIdRef.current = requestId;
        setRecommendationsLoading(true);
        setRecommendationsError(null);

        try {
            const response = await boardsApi.recommendTemplates(projectId, {
                title: normalizeOptionalDraftField(draft.title),
                comment: normalizeOptionalDraftField(draft.comment),
                board_type: normalizeOptionalDraftField(draft.boardType),
                limit: 5,
            });

            // Игнорируем устаревшие ответы, если пользователь успел запустить новый запрос.
            if (requestId !== recommendationsRequestIdRef.current) {
                return;
            }

            setRecommendedTemplates(Array.isArray(response.templates) ? response.templates : []);
        } catch (error) {
            console.error('[project] Ошибка загрузки рекомендаций шаблонов досок', error);

            if (requestId !== recommendationsRequestIdRef.current) {
                return;
            }

            setRecommendedTemplates([]);
            setRecommendationsError('Не удалось подобрать рекомендации шаблонов');
        } finally {
            if (requestId === recommendationsRequestIdRef.current) {
                setRecommendationsLoading(false);
            }
        }
    };

    return {
        templates,
        templatesLoading,
        templatesError,
        recommendedTemplates,
        recommendationsLoading,
        recommendationsError,
        loadRecommendations,
    };
};
