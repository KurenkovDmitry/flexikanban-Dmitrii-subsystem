/**
 * @module projectFile
 * @description Тип файла, прикреплённого к проекту.
 */

/** Файл, загруженный в контексте проекта */
export interface ProjectFile {
    /** Уникальный идентификатор сущности. */
    id: string;
    /** Идентификатор связанного проекта. */
    project_id: string;
    /** URL загруженного файла. */
    file_url: string;
    /** MIME-тип или общий тип файла. */
    file_type: string;
    /** Дата и время загрузки файла. */
    uploaded_at: string;
    /** Имя файла (опционально, для удобства отображения в UI) */
    file_name?: string;
    /** Значение поля `size`. */
    size?: number;
    /** Значение поля `mime_type`. */
    mime_type?: string;
    /** Нужно ли скрывать изображение до подтверждения пользователя. */
    needs_blur?: boolean;
    /** Ожидает ли изображение завершения модерации. */
    moderation_pending?: boolean;
    /** Дата и время создания сущности. */
    created_at?: string;
}
