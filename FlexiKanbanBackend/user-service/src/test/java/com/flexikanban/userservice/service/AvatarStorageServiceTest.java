package com.flexikanban.userservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvatarStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void storeAvatarRejectsNullFile() {
        AvatarStorageService service = newService(1024 * 1024);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(null, UUID.randomUUID()));
        assertEquals("Файл аватарки не передан", ex.getMessage(), "input.file=null expected.message='Файл аватарки не передан' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsEmptyFile() {
        AvatarStorageService service = newService(1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", new byte[0]);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Файл аватарки не передан", ex.getMessage(), "input.file.size=0 expected.message='Файл аватарки не передан' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsNullUserId() {
        AvatarStorageService service = newService(1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("png", 8, 8));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, null));
        assertEquals("Не задан идентификатор пользователя", ex.getMessage(),
                "input.userId=null expected.message='Не задан идентификатор пользователя' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsOversizedFile() {
        AvatarStorageService service = newService(10);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("png", 4, 4));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Размер файла превышает допустимый предел", ex.getMessage(), "input.maxBytes=10 expected.message='Размер файла превышает допустимый предел' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsUnsupportedContentType() {
        AvatarStorageService service = newService(1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.bmp", "image/bmp", createImageBytes("png", 8, 8));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Недопустимый тип файла", ex.getMessage(), "input.contentType=image/bmp expected.message='Недопустимый тип файла' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsArchiveSignatureEvenWithImageContentType() {
        AvatarStorageService service = newService(1024 * 1024);
        byte[] zipHeaderPayload = new byte[]{'P', 'K', 3, 4, 20, 0, 8, 0};
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", zipHeaderPayload);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Запрещено загружать архивы в качестве аватарки", ex.getMessage(),
                "input.signature=zip expected.message='Запрещено загружать архивы в качестве аватарки' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarRejectsNonImagePayload() {
        AvatarStorageService service = newService(1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", "not-an-image".getBytes());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Файл не является поддерживаемым изображением", ex.getMessage(),
                "input.payload=not-an-image expected.message='Файл не является поддерживаемым изображением' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void storeAvatarStoresValidPngAndReturnsPublicUrl() throws IOException {
        AvatarStorageService service = newService(1024 * 1024);
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("png", 32, 32));

        String url = service.storeAvatar(file, userId);

        assertTrue(url.startsWith("/avatars/" + userId + "/"),
                "input.userId=%s expected.urlPrefix=/avatars/%s/ actual.url=%s".formatted(userId, userId, url));
        String fileName = url.substring(url.lastIndexOf('/') + 1);
        Path saved = tempDir.resolve(userId.toString()).resolve(fileName);
        assertTrue(Files.exists(saved), "input.savedPath=%s expected.exists=true actual.exists=false".formatted(saved));
        assertTrue(Files.size(saved) > 0, "input.savedPath=%s expected.size>0 actual.size=%d".formatted(saved, Files.size(saved)));
    }

    @Test
    void storeAvatarRemovesPreviousFilesForSameUser() throws IOException {
        AvatarStorageService service = newService(1024 * 1024);
        UUID userId = UUID.randomUUID();

        String firstUrl = service.storeAvatar(
                new MockMultipartFile("avatar", "avatar-1.png", "image/png", createImageBytes("png", 24, 24)),
                userId
        );
        String secondUrl = service.storeAvatar(
                new MockMultipartFile("avatar", "avatar-2.png", "image/png", createImageBytes("png", 32, 32)),
                userId
        );

        Path userDirectory = tempDir.resolve(userId.toString());
        Path firstFile = userDirectory.resolve(firstUrl.substring(firstUrl.lastIndexOf('/') + 1));
        Path secondFile = userDirectory.resolve(secondUrl.substring(secondUrl.lastIndexOf('/') + 1));

        assertTrue(Files.notExists(firstFile), "input.firstAvatar=%s expected.deleted=true actual.exists=%s".formatted(firstFile, Files.exists(firstFile)));
        assertTrue(Files.exists(secondFile), "input.secondAvatar=%s expected.exists=true actual.exists=false".formatted(secondFile));
        try (var files = Files.list(userDirectory)) {
            assertEquals(1L, files.filter(Files::isRegularFile).count(),
                    "expected.userAvatarFileCount=1 actual!=1 in %s".formatted(userDirectory));
        }
    }

    @Test
    void loadAvatarRejectsNullUserId() {
        AvatarStorageService service = newService(1024 * 1024);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.loadAvatar(null, "avatar.png"));
        assertEquals("Не задан идентификатор пользователя", ex.getMessage(),
                "input.userId=null expected.message='Не задан идентификатор пользователя' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadAvatarRejectsBlankFileName() {
        AvatarStorageService service = newService(1024 * 1024);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.loadAvatar(UUID.randomUUID(), " "));
        assertEquals("Не указано имя файла", ex.getMessage(),
                "input.fileName=' ' expected.message='Не указано имя файла' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadAvatarRejectsMissingFile() {
        AvatarStorageService service = newService(1024 * 1024);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.loadAvatar(UUID.randomUUID(), "missing.png"));
        assertEquals("Аватар не найден", ex.getMessage(),
                "input.fileName=missing.png expected.message='Аватар не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadAvatarReturnsResourceForStoredFile() {
        AvatarStorageService service = newService(1024 * 1024);
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("png", 40, 24));
        String url = service.storeAvatar(file, userId);
        String fileName = url.substring(url.lastIndexOf('/') + 1);

        AvatarStorageService.AvatarFile loaded = service.loadAvatar(userId, fileName);

        assertNotNull(loaded.resource(), "input.fileName=%s expected.resource!=null actual.resource=null".formatted(fileName));
        assertTrue(loaded.resource().exists(), "input.fileName=%s expected.resource.exists=true actual.resource.exists=false".formatted(fileName));
        assertTrue(loaded.resource().isReadable(), "input.fileName=%s expected.resource.readable=true actual.resource.readable=false".formatted(fileName));
    }

    @Test
    void deleteAllAvatarsRemovesStoredFilesAndDirectory() {
        AvatarStorageService service = newService(1024 * 1024);
        UUID userId = UUID.randomUUID();
        service.storeAvatar(new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("png", 40, 24)), userId);

        service.deleteAllAvatars(userId);

        Path userDirectory = tempDir.resolve(userId.toString());
        assertTrue(Files.notExists(userDirectory), "input.userDirectory=%s expected.deleted=true actual.exists=%s".formatted(userDirectory, Files.exists(userDirectory)));
    }

    @Test
    void storeAvatarRejectsGifPayloadEvenWhenMimePretendsToBePng() {
        AvatarStorageService service = newService(1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", createImageBytes("gif", 8, 8));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.storeAvatar(file, UUID.randomUUID()));
        assertEquals("Неподдерживаемый формат изображения", ex.getMessage(),
                "input.actualFormat=gif expected.message='Неподдерживаемый формат изображения' actual.message='%s'".formatted(ex.getMessage()));
    }

    private AvatarStorageService newService(long maxSizeBytes) {
        AvatarStorageService service = new AvatarStorageService(
                tempDir.toString(),
                "/avatars",
                maxSizeBytes,
                4096,
                4096,
                4096L * 4096L
        );
        service.ensureStorageDirectoryExists();
        return service;
    }

    private static byte[] createImageBytes(String format, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, new Color((x * 23) % 255, (y * 29) % 255, ((x + y) * 17) % 255).getRGB());
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Failed to create image for tests", e);
        }
    }
}
