/**
 * @module pages/project/views/ProjectFilesWidget
 * @description Адаптер общего файлового виджета для страницы проекта.
 */

import { FilesWidget } from '../../../components/files-widget/views/FilesWidget';
import type { ProjectFile } from '../../../types/projectFile';
import { PROJECT_PAGE_TEXT } from '../constants/project.constants';

/** Стабильная ссылка — не пересоздаётся при ре-рендерах */
const projectPreviewSrcBuilder = (fileId: string) => `/projects/files/${fileId}`;

/** Пропсы файлового виджета проекта */
interface ProjectFilesWidgetProps {
    files: ProjectFile[];
    onUpload: (file: File) => void;
    onDelete: (fileId: string) => void;
    onDownload: (fileId: string) => void;
    loading?: boolean;
}

/**
 * Отрисовывает файловую секцию проекта через общий UI-компонент.
 * @param props - Пропсы файловой секции проекта
 * @returns JSX-элемент файлов проекта
 */
export const ProjectFilesWidget = ({
    files,
    onUpload,
    onDelete,
    onDownload,
    loading,
}: ProjectFilesWidgetProps) => (
    <FilesWidget
        title={PROJECT_PAGE_TEXT.filesTitle}
        files={files}
        loading={loading}
        onUpload={onUpload}
        onDelete={onDelete}
        onDownload={onDownload}
        previewSrcBuilder={projectPreviewSrcBuilder}
    />
);
