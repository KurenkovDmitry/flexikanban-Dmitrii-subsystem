/**
 * @module UtilsBrowserFileDownload
 * @description Вспомогательные функции для безопасного скачивания blob-файлов
 * в браузере из page-level API страницы проекта.
 */

const DEFAULT_DOWNLOAD_FILE_NAME = 'downloaded_file';

/**
 * Извлекает имя файла из заголовка Content-Disposition.
 * @param contentDisposition - Значение заголовка ответа
 * @returns Нормализованное имя файла или fallback-значение
 */
const extractFileNameFromDisposition = (contentDisposition?: string): string => {
    if (!contentDisposition) {
        return DEFAULT_DOWNLOAD_FILE_NAME;
    }

    const fileNameMatch = contentDisposition.match(/filename="?([^"]+)"?/);

    if (!fileNameMatch?.[1]) {
        return DEFAULT_DOWNLOAD_FILE_NAME;
    }

    return fileNameMatch[1].replace(/_+$/, '');
};

/**
 * Запускает скачивание blob-файла через временный `a`-элемент.
 * @param fileBlob - Blob-данные файла
 * @param contentDisposition - Значение заголовка Content-Disposition
 */
export const downloadBlobFile = (fileBlob: Blob, contentDisposition?: string): void => {
    const objectUrl = window.URL.createObjectURL(fileBlob);
    const link = document.createElement('a');

    link.href = objectUrl;
    link.setAttribute('download', extractFileNameFromDisposition(contentDisposition));

    document.body.appendChild(link);
    link.click();

    window.URL.revokeObjectURL(objectUrl);
    document.body.removeChild(link);
};
