/**
 * @module ComponentsCreateboardmodal
 * @description Модальное окно создания доски с поддержкой реальных backend-шаблонов,
 * рекомендаций и fallback-значений из структуры шаблона.
 */

import { useState } from 'react';
import {
    Alert,
    Button,
    CircularProgress,
    FormControl,
    InputLabel,
    MenuItem,
    Select,
    TextField,
    Typography,
} from '@mui/material';

import {
    BaseModal,
    CancelButton,
    INPUT_SX,
    PrimaryButton,
    SELECT_MENU_PROPS,
} from '../../../components/modals';
import type { Board, RecommendedBoardTemplate } from '../../../types/board';
import { useBoardTemplateCatalog } from '../hooks/useBoardTemplateCatalog';

import styles from './create-board-modal.module.scss';

/** Пропсы модального окна создания доски. */
interface CreateBoardModalProps {
    /** Флаг открытого модального окна. */
    open: boolean;
    /** Обработчик закрытия модального окна. */
    onClose: () => void;
    /** Обработчик успешного создания доски. */
    onCreate: (board: Partial<Board>) => Promise<void>;
    /** Идентификатор проекта, в котором создаётся доска. */
    projectId?: string;
}

/**
 * Собирает короткие подписи для объяснения, почему backend порекомендовал шаблон.
 * @param recommendation - Рекомендация backend-сервиса
 * @returns Список причин совпадения для показа в UI
 */
const getRecommendationReasons = (recommendation: RecommendedBoardTemplate): string[] => {
    const reasons: string[] = [];

    if (recommendation.matched_board_types?.length) {
        reasons.push(`Тип: ${recommendation.matched_board_types.join(', ')}`);
    }
    if (recommendation.matched_status_keys?.length) {
        reasons.push(`Статусы: ${recommendation.matched_status_keys.slice(0, 3).join(', ')}`);
    }
    if (recommendation.matched_board_style_keys?.length) {
        reasons.push(`Стиль доски: ${recommendation.matched_board_style_keys.slice(0, 3).join(', ')}`);
    }
    if (recommendation.matched_personal_style_keys?.length) {
        reasons.push(`Персонализация: ${recommendation.matched_personal_style_keys.slice(0, 3).join(', ')}`);
    }
    if (recommendation.matched_project_signals?.length) {
        reasons.push(`Архитектура: ${recommendation.matched_project_signals.slice(0, 3).join(', ')}`);
    }

    return reasons.slice(0, 3);
};

/**
 * Компонент CreateBoardModal.
 * @param props - Свойства модального окна создания доски
 * @returns JSX-разметка модального окна создания доски
 */
export const CreateBoardModal = ({
    open,
    onClose,
    onCreate,
    projectId,
}: CreateBoardModalProps) => {
    const [title, setTitle] = useState('');
    const [comment, setComment] = useState('');
    const [boardTypeOverride, setBoardTypeOverride] = useState('');
    const [templateId, setTemplateId] = useState('');
    const [isSubmitting, setIsSubmitting] = useState(false);
    const [submitError, setSubmitError] = useState<string | null>(null);
    const [hasRequestedRecommendations, setHasRequestedRecommendations] = useState(false);
    const [recommendationsDirty, setRecommendationsDirty] = useState(false);

    const {
        templates,
        templatesLoading,
        templatesError,
        recommendedTemplates,
        recommendationsLoading,
        recommendationsError,
        loadRecommendations,
    } = useBoardTemplateCatalog({
        projectId,
        open,
    });

    const selectedRecommendation = recommendedTemplates.find(
        (recommendation) => recommendation.template?.id === templateId,
    ) ?? null;

    const selectedTemplate = templates.find((template) => template.id === templateId)
        ?? selectedRecommendation?.template
        ?? null;

    const recommendedTemplateIds = new Set(
        recommendedTemplates
            .map((recommendation) => recommendation.template?.id)
            .filter((value): value is string => Boolean(value)),
    );

    const templateTitle = typeof selectedTemplate?.structure?.title === 'string'
        ? selectedTemplate.structure.title.trim()
        : '';
    const templateComment = typeof selectedTemplate?.structure?.comment === 'string'
        ? selectedTemplate.structure.comment.trim()
        : '';
    const templateBoardType = typeof selectedTemplate?.structure?.board_type === 'string'
        ? selectedTemplate.structure.board_type.trim()
        : '';
    const templateStatusKeys = Object.keys(selectedTemplate?.structure?.status ?? {});
    const templateBoardStyleKeys = Object.keys(selectedTemplate?.structure?.board_style ?? {});
    const templatePersonalStyleKeys = Object.keys(selectedTemplate?.structure?.personal_style ?? {});
    const templateArchitectureLayers = selectedTemplate?.structure?.project_architecture_layers ?? [];
    const effectiveBoardType = boardTypeOverride.trim() || templateBoardType || 'kanban';
    const canSubmit = Boolean(title.trim() || templateTitle) && !isSubmitting;
    const recommendationButtonLabel = hasRequestedRecommendations
        ? 'Обновить рекомендации'
        : 'Подобрать шаблоны';

    /**
     * Помечает рекомендации как устаревшие после изменения черновика.
     */
    const markRecommendationsDirty = () => {
        if (!hasRequestedRecommendations) {
            return;
        }

        setRecommendationsDirty(true);
    };

    /**
     * Обрабатывает изменение названия доски.
     * @param value - Новое значение названия
     */
    const handleTitleChange = (value: string) => {
        setTitle(value);
        markRecommendationsDirty();
    };

    /**
     * Обрабатывает изменение описания доски.
     * @param value - Новое значение описания
     */
    const handleCommentChange = (value: string) => {
        setComment(value);
        markRecommendationsDirty();
    };

    /**
     * Обрабатывает изменение явного типа доски.
     * @param value - Новое значение типа доски
     */
    const handleBoardTypeChange = (value: string) => {
        setBoardTypeOverride(value);
        markRecommendationsDirty();
    };

    /**
     * Загружает рекомендации backend для текущего черновика доски.
     */
    const handleLoadRecommendations = async () => {
        await loadRecommendations({
            title,
            comment,
            boardType: boardTypeOverride,
        });

        setHasRequestedRecommendations(true);
        setRecommendationsDirty(false);
    };

    /**
     * Закрывает модальное окно и сбрасывает локальный черновик.
     */
    const handleClose = () => {
        setTitle('');
        setComment('');
        setBoardTypeOverride('');
        setTemplateId('');
        setIsSubmitting(false);
        setSubmitError(null);
        setHasRequestedRecommendations(false);
        setRecommendationsDirty(false);
        onClose();
    };

    /**
     * Создаёт доску на основе заполненного черновика.
     */
    const handleSubmit = async () => {
        const normalizedTitle = title.trim();
        const normalizedComment = comment.trim();
        const normalizedBoardType = boardTypeOverride.trim();

        if (!normalizedTitle && !templateTitle) {
            setSubmitError('Укажите название доски или выберите шаблон с названием по умолчанию');
            return;
        }

        setSubmitError(null);
        setIsSubmitting(true);

        try {
            const boardData: Partial<Board> = {
                title: normalizedTitle || undefined,
                comment: normalizedComment || undefined,
                board_type: normalizedBoardType || undefined,
                template_id: templateId || undefined,
            };

            await onCreate(boardData);
            handleClose();
        } catch (error) {
            console.error('[project] Ошибка создания доски', error);
            setSubmitError('Не удалось создать доску. Проверьте поля формы и попробуйте ещё раз.');
        } finally {
            setIsSubmitting(false);
        }
    };

    return (
        <BaseModal
            open={open}
            onClose={handleClose}
            title="Создать новую доску"
            maxWidth="md"
            dialogProps={{
                slotProps: {
                    paper: {
                        sx: {
                            minWidth: 'min(680px, calc(100vw - 32px))',
                        },
                    },
                },
            }}
            contentClassName={styles.content}
            actions={(
                <>
                    <CancelButton onClick={handleClose} disabled={isSubmitting} />
                    <PrimaryButton onClick={handleSubmit} disabled={!canSubmit}>
                        {isSubmitting ? 'Создаём...' : 'Создать'}
                    </PrimaryButton>
                </>
            )}
        >
            {templatesError && (
                <Alert severity="warning" variant="outlined">
                    {templatesError}
                </Alert>
            )}

            {submitError && (
                <Alert severity="error" variant="outlined">
                    {submitError}
                </Alert>
            )}

            <TextField
                label="Название доски"
                value={title}
                onChange={(event) => handleTitleChange(event.target.value)}
                fullWidth
                required={!templateTitle}
                autoFocus
                placeholder={templateTitle || 'Например: Sprint board'}
                helperText={
                    templateTitle
                        ? `Можно оставить пустым, тогда будет использовано название из шаблона: «${templateTitle}».`
                        : 'Поле обязательно, если выбранный шаблон не задаёт название по умолчанию.'
                }
                sx={INPUT_SX}
            />

            <TextField
                label="Описание"
                value={comment}
                onChange={(event) => handleCommentChange(event.target.value)}
                fullWidth
                multiline
                rows={3}
                placeholder={templateComment || 'Кратко опишите назначение доски'}
                helperText={
                    templateComment
                        ? 'Можно оставить пустым, тогда будет использовано описание из шаблона.'
                        : 'Поле необязательно.'
                }
                sx={INPUT_SX}
            />

            <TextField
                label="Тип доски (опционально)"
                value={boardTypeOverride}
                onChange={(event) => handleBoardTypeChange(event.target.value)}
                fullWidth
                placeholder={templateBoardType || 'Например: kanban, scrum, timeline'}
                helperText={
                    boardTypeOverride.trim()
                        ? templateBoardType
                            ? `Явно заданный тип переопределит тип шаблона: ${templateBoardType}.`
                            : 'Будет использован как явный тип доски.'
                        : templateBoardType
                            ? `Если оставить поле пустым, будет использован тип из шаблона: ${templateBoardType}.`
                            : 'Если оставить поле пустым, будет использован тип kanban по умолчанию.'
                }
                sx={INPUT_SX}
            />

            <div className={styles.recommendationsPanel}>
                <div className={styles.recommendationsHeader}>
                    <div className={styles.recommendationsHeaderText}>
                        <Typography variant="subtitle2" className={styles.recommendationsTitle}>
                            Рекомендации шаблонов
                        </Typography>
                        <Typography variant="caption" className={styles.recommendationsDescription}>
                            Подбор выполняется только по кнопке, чтобы не отправлять запрос на каждый введенный символ.
                        </Typography>
                    </div>

                    <div className={styles.recommendationsActions}>
                        {recommendationsLoading && (
                            <div className={styles.recommendationsLoading}>
                                <CircularProgress size={16} />
                                <Typography variant="caption" className={styles.loadingText}>
                                    Подбираем
                                </Typography>
                            </div>
                        )}

                        <Button
                            variant="outlined"
                            size="small"
                            onClick={() => void handleLoadRecommendations()}
                            disabled={recommendationsLoading || !projectId}
                            className={styles.recommendButton}
                        >
                            {recommendationButtonLabel}
                        </Button>
                    </div>
                </div>

                {recommendationsError && (
                    <Alert severity="info" variant="outlined">
                        {recommendationsError}
                    </Alert>
                )}

                {recommendationsDirty && (
                    <Alert severity="warning" variant="outlined">
                        Черновик изменился. Обновите рекомендации, чтобы получить актуальную подборку.
                    </Alert>
                )}

                {!recommendationsError && !recommendationsLoading && !hasRequestedRecommendations && (
                    <Typography variant="body2" className={styles.infoText}>
                        Нажмите «{recommendationButtonLabel}», когда заполните черновик или зададите тип доски.
                    </Typography>
                )}

                {!recommendationsError
                    && recommendedTemplates.length === 0
                    && !recommendationsLoading
                    && hasRequestedRecommendations && (
                    <Typography variant="body2" className={styles.infoText}>
                        Явных совпадений не нашли. Можно выбрать любой доступный шаблон из полного списка ниже.
                    </Typography>
                )}

                {recommendedTemplates.length > 0 && (
                    <div className={styles.recommendedGrid}>
                        {recommendedTemplates.map((recommendation) => {
                            const template = recommendation.template;
                            const isSelected = template?.id === templateId;
                            const reasons = getRecommendationReasons(recommendation);

                            if (!template) {
                                return null;
                            }

                            return (
                                <button
                                    key={template.id}
                                    type="button"
                                    onClick={() => setTemplateId(template.id)}
                                    className={`${styles.recommendationCard} ${isSelected ? styles.recommendationCardSelected : ''}`}
                                >
                                    <div className={styles.recommendationCardHeader}>
                                        <Typography variant="subtitle2" className={styles.recommendationCardTitle}>
                                            {template.name}
                                        </Typography>
                                        <span className={styles.scoreBadge}>
                                            {recommendation.score}%
                                        </span>
                                    </div>

                                    {template.description && (
                                        <Typography
                                            variant="body2"
                                            className={`${styles.recommendationCardDescription} ${reasons.length > 0 ? styles.recommendationCardDescriptionWithReasons : ''}`}
                                        >
                                            {template.description}
                                        </Typography>
                                    )}

                                    {reasons.length > 0 && (
                                        <div className={styles.reasonList}>
                                            {reasons.map((reason) => (
                                                <span key={reason} className={styles.reasonChip}>
                                                    {reason}
                                                </span>
                                            ))}
                                        </div>
                                    )}
                                </button>
                            );
                        })}
                    </div>
                )}
            </div>

            <FormControl fullWidth sx={INPUT_SX}>
                <InputLabel>Шаблон</InputLabel>
                <Select
                    value={templateId}
                    label="Шаблон"
                    onChange={(event) => setTemplateId(event.target.value as string)}
                    MenuProps={SELECT_MENU_PROPS}
                >
                    <MenuItem value="">
                        <em>Без шаблона</em>
                    </MenuItem>

                    {templates.map((template) => (
                        <MenuItem key={template.id} value={template.id}>
                            <div className={styles.templateOption}>
                                <div className={styles.templateOptionText}>
                                    <Typography variant="body2" className={styles.templateOptionTitle}>
                                        {template.name}
                                    </Typography>
                                    {template.description && (
                                        <Typography variant="caption" className={styles.templateOptionDescription}>
                                            {template.description}
                                        </Typography>
                                    )}
                                </div>

                                {recommendedTemplateIds.has(template.id) && (
                                    <span className={styles.recommendedBadge}>
                                        Рекомендован
                                    </span>
                                )}
                            </div>
                        </MenuItem>
                    ))}
                </Select>
            </FormControl>

            {templatesLoading && templates.length === 0 && (
                <div className={styles.templatesLoading}>
                    <CircularProgress size={18} />
                    <Typography variant="body2" className={styles.loadingText}>
                        Загружаем доступные шаблоны досок...
                    </Typography>
                </div>
            )}

            {selectedTemplate && (
                <div className={styles.templateSummary}>
                    <div className={styles.templateSummaryHeader}>
                        <Typography variant="subtitle2" className={styles.templateSummaryTitle}>
                            Выбран шаблон: {selectedTemplate.name}
                        </Typography>

                        {selectedRecommendation && (
                            <span className={styles.templateSummaryScore}>
                                Совпадение {selectedRecommendation.score}%
                            </span>
                        )}
                    </div>

                    {selectedTemplate.description && (
                        <Typography variant="body2" className={styles.templateSummaryDescription}>
                            {selectedTemplate.description}
                        </Typography>
                    )}

                    <div className={styles.tagList}>
                        {templateBoardType && (
                            <span className={styles.accentTag}>
                                Тип по умолчанию: {templateBoardType}
                            </span>
                        )}
                        {templateTitle && (
                            <span className={styles.neutralTag}>
                                Есть заголовок по умолчанию
                            </span>
                        )}
                        {templateComment && (
                            <span className={styles.neutralTag}>
                                Есть описание по умолчанию
                            </span>
                        )}
                    </div>

                    {templateTitle && (
                        <Typography variant="body2" className={styles.summaryText}>
                            Заголовок из шаблона: {templateTitle}
                        </Typography>
                    )}

                    {templateComment && (
                        <Typography variant="body2" className={styles.summaryText}>
                            Описание из шаблона: {templateComment}
                        </Typography>
                    )}

                    {templateStatusKeys.length > 0 && (
                        <Typography variant="body2" className={styles.summaryMeta}>
                            Ключи статуса: {templateStatusKeys.join(', ')}
                        </Typography>
                    )}

                    {templateBoardStyleKeys.length > 0 && (
                        <Typography variant="body2" className={styles.summaryMeta}>
                            Ключи стиля доски: {templateBoardStyleKeys.join(', ')}
                        </Typography>
                    )}

                    {templatePersonalStyleKeys.length > 0 && (
                        <Typography variant="body2" className={styles.summaryMeta}>
                            Ключи персонального стиля: {templatePersonalStyleKeys.join(', ')}
                        </Typography>
                    )}

                    {templateArchitectureLayers.length > 0 && (
                        <Typography variant="body2" className={styles.summaryMeta}>
                            Архитектурные слои проекта в шаблоне: {templateArchitectureLayers.join(', ')}
                        </Typography>
                    )}
                </div>
            )}

            <Typography variant="caption" className={styles.footerHint}>
                Если оставить поле пустым, будет использовано значение из шаблона. Для типа доски финальный fallback идёт к
                {' '}
                <code>kanban</code>
                , а эффективный тип текущего черновика сейчас:
                {' '}
                {effectiveBoardType}
                .
            </Typography>
        </BaseModal>
    );
};
