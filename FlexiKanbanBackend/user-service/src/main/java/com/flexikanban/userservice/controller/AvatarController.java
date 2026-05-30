package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.service.AvatarStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Публичный контроллер выдачи аватаров пользователей.
 */
@RestController
@RequestMapping("/avatars")
@RequiredArgsConstructor
public class AvatarController {

    /**
     * Защитный content-type по умолчанию,
     * если определить реальный MIME-тип не удалось.
     */
    private static final MediaType DEFAULT_CONTENT_TYPE = MediaType.APPLICATION_OCTET_STREAM;

    /**
     * Время публичного кэширования аватара.
     *
     * <p>В текущем хранилище имена файлов генерируются случайно,
     * поэтому при замене аватара URL обычно меняется и кэш инвалидируется естественным образом.</p>
     */
    private static final Duration AVATAR_CACHE_TTL = Duration.ofHours(24);

    private final AvatarStorageService avatarStorageService;

    /**
     * Возвращает аватар пользователя по userId и fileName.
     */
    @GetMapping("/{userId}/{fileName:.+}")
    public ResponseEntity<Resource> getAvatar(@PathVariable UUID userId,
                                              @PathVariable String fileName) {
        try {
            // Получаем ресурс и определённый сервисом MIME-тип.
            AvatarStorageService.AvatarFile avatar = avatarStorageService.loadAvatar(userId, fileName);

            // Нормализуем MIME-тип и при любой проблеме используем безопасный fallback.
            MediaType mediaType = resolveMediaType(avatar.contentType());

            // Формируем безопасный inline Content-Disposition,
            // чтобы имя файла не ломало заголовок и корректно отображалось в браузере.
            String safeContentDisposition = ContentDisposition.inline()
                    .filename(sanitizeFileName(fileName), StandardCharsets.UTF_8)
                    .build()
                    .toString();

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(AVATAR_CACHE_TTL).cachePublic())
                    .header(HttpHeaders.CONTENT_DISPOSITION, safeContentDisposition)
                    .body(avatar.resource());
        } catch (IllegalArgumentException ex) {
            // Некорректный путь, отсутствие файла или недопустимый запрос снаружи
            // не различаем детально и возвращаем единый 404.
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Безопасно преобразует строковый MIME-тип в MediaType.
     */
    private MediaType resolveMediaType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return DEFAULT_CONTENT_TYPE;
        }

        try {
            return MediaType.parseMediaType(contentType);
        } catch (InvalidMediaTypeException ex) {
            return DEFAULT_CONTENT_TYPE;
        }
    }

    /**
     * Очищает имя файла перед помещением в HTTP-заголовок.
     */
    private String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "avatar";
        }

        // Убираем символы переноса строки и разделители пути,
        // чтобы имя оставалось безопасным для заголовка и не выглядело как путь.
        return fileName
                .replace('\\', '_')
                .replace('/', '_')
                .replace("\r", "_")
                .replace("\n", "_")
                .trim();
    }
}
