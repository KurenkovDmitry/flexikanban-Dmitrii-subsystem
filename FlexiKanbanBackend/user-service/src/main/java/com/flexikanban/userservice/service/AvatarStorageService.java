package com.flexikanban.userservice.service;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Сервис хранения и чтения файлов аватаров пользователей.
 *
 * <p>Назначение сервиса:
 * принять загруженный пользователем файл изображения, выполнить базовые проверки безопасности,
 * сохранить файл в файловой системе и затем предоставить возможность безопасно загрузить его обратно.</p>
 *
 * <p>Что делает сервис:
 * <ul>
 *   <li>создает каталог хранения при старте приложения</li>
 *   <li>проверяет размер файла</li>
 *   <li>проверяет MIME-тип файла</li>
 *   <li>проверяет, что файл не является архивом</li>
 *   <li>проверяет, что файл действительно является поддерживаемым изображением</li>
 *   <li>проверяет ограничения на размеры изображения</li>
 *   <li>сохраняет файл в персональную директорию пользователя</li>
 *   <li>строит публичный URL для доступа к файлу</li>
 *   <li>загружает ранее сохраненный файл по userId и fileName</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * сервис работает с файловой системой напрямую, поэтому особое значение имеют:
 * <ul>
 *   <li>защита от path traversal</li>
 *   <li>проверка допустимых форматов</li>
 *   <li>ограничения на размер и размеры изображения</li>
 *   <li>проверка файла не только по расширению, но и по фактическому содержимому</li>
 * </ul>
 * </p>
 *
 * <p>Текущая реализация ориентирована на простое локальное файловое хранилище.
 * При переходе на S3 / MinIO / CDN / object storage потребуется адаптация слоя хранения.</p>
 */
@Slf4j
@Service
public class AvatarStorageService {

    /**
     * MIME-типы, которые считаются допустимыми для аватара.
     *
     * <p>GIF сознательно исключён:
     * animated avatar в текущем сервисе не нужен и только расширяет поверхность риска.</p>
     */
    private static final String MIME_TYPE_PNG = "image/png";
    private static final String MIME_TYPE_JPEG = "image/jpeg";
    private static final String MIME_TYPE_JPG = "image/jpg";

    /**
     * Расширения файлов, которые сам сервис использует при сохранении.
     */
    private static final String FILE_EXTENSION_PNG = ".png";
    private static final String FILE_EXTENSION_JPG = ".jpg";

    /**
     * Длина буфера, достаточная для распознавания основных сигнатур архивов.
     */
    private static final int ARCHIVE_SIGNATURE_BYTES = 8;

    /**
     * Список MIME-типов, которые разрешено принимать как аватар.
     *
     * <p>Проверка идет по значению {@link MultipartFile#getContentType()}.
     * Это полезная, но не абсолютно достаточная проверка, поэтому ниже
     * дополнительно идет анализ содержимого файла через ImageIO.</p>
     */
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            MIME_TYPE_PNG,
            MIME_TYPE_JPEG,
            MIME_TYPE_JPG
    );

    /**
     * Карта соответствия имени формата изображения и расширения файла,
     * которое будет использовано при сохранении.
     *
     * <p>Нужна для того, чтобы:
     * <ul>
     *   <li>не доверять исходному имени файла пользователя</li>
     *   <li>формировать контролируемое расширение на основе реально распознанного формата</li>
     * </ul>
     * </p>
     */
    private static final Map<String, String> FORMAT_TO_EXTENSION = createFormatExtensionMap();

    /**
     * Абсолютный нормализованный путь к корневой директории хранения аватаров.
     */
    private final Path storageLocation;

    /**
     * Базовый публичный URL, который будет использоваться для формирования ссылки на аватар.
     *
     * <p>Может быть:
     * <ul>
     *   <li>относительным путем, например /avatars</li>
     *   <li>полным URL, например https://cdn.example.com/avatars</li>
     * </ul>
     * </p>
     */
    private final String publicBaseUrl;

    /**
     * Максимально допустимый размер загружаемого файла в байтах.
     */
    private final long maxFileSizeBytes;

    /**
     * Максимально допустимая ширина изображения в пикселях.
     */
    private final int maxWidth;

    /**
     * Максимально допустимая высота изображения в пикселях.
     */
    private final int maxHeight;

    /**
     * Максимально допустимое общее количество пикселей изображения.
     *
     * <p>Нужно как дополнительная защита от слишком больших изображений
     * и некоторых сценариев resource exhaustion / decompression bomb-подобных нагрузок.</p>
     */
    private final long maxTotalPixels;

    /**
     * Конструктор сервиса хранения аватаров.
     *
     * <p>Получает настройки из application.yml / application.properties
     * и подготавливает финальные значения для работы.</p>
     *
     * @param storageLocation путь к каталогу хранения аватаров
     * @param publicBaseUrl базовый URL для публичной ссылки на аватар
     * @param maxFileSizeBytes максимальный размер файла в байтах
     * @param maxWidth максимальная ширина изображения
     * @param maxHeight максимальная высота изображения
     * @param maxTotalPixels максимальное общее число пикселей
     */
    public AvatarStorageService(
            @Value("${avatar.storage.location:uploads/avatars}") String storageLocation,
            @Value("${avatar.storage.base-url:/avatars}") String publicBaseUrl,
            @Value("${avatar.storage.max-file-size-bytes:5242880}") long maxFileSizeBytes,
            @Value("${avatar.storage.max-width:4096}") int maxWidth,
            @Value("${avatar.storage.max-height:4096}") int maxHeight,
            @Value("${avatar.storage.max-total-pixels:16777216}") long maxTotalPixels
    ) {

        if (storageLocation == null || storageLocation.isBlank()) {
            throw new IllegalArgumentException("avatar.storage.location не должен быть пустым");
        }
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalArgumentException("avatar.storage.base-url не должен быть пустым");
        }
        if (maxFileSizeBytes <= 0) {
            throw new IllegalArgumentException("avatar.storage.max-file-size-bytes должен быть > 0");
        }
        if (maxWidth <= 0 || maxHeight <= 0) {
            throw new IllegalArgumentException("avatar.storage.max-width и avatar.storage.max-height должны быть > 0");
        }
        if (maxTotalPixels <= 0) {
            throw new IllegalArgumentException("avatar.storage.max-total-pixels должен быть > 0");
        }

        // Нормализуем путь хранения и переводим его в абсолютный путь,
        // чтобы последующие проверки startsWith(...) были предсказуемыми.
        this.storageLocation = Paths.get(storageLocation).toAbsolutePath().normalize();

        // Убираем завершающий "/" у base-url, чтобы далее не получить "//" при конкатенации.
        this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;

        // Сохраняем остальные лимиты как есть из конфигурации.
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.maxWidth = maxWidth;
        this.maxHeight = maxHeight;
        this.maxTotalPixels = maxTotalPixels;
    }

    /**
     * Гарантирует существование корневого каталога хранения аватаров после создания бина.
     *
     * <p>Если каталог не существует — он будет создан.
     * Если создать каталог не удалось, сервис не сможет безопасно работать,
     * поэтому приложение падает с IllegalStateException.</p>
     */
    @PostConstruct
    void ensureStorageDirectoryExists() {
        try {

            // Создаем директорию и при необходимости все недостающие родительские каталоги.
            Files.createDirectories(storageLocation);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось подготовить каталог для хранения аватаров", e);
        }
    }

    /**
     * Сохраняет аватар пользователя в файловой системе.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>проверяет, что файл передан и не пустой</li>
     *   <li>валидирует тип и размер файла</li>
     *   <li>читает реальные параметры изображения</li>
     *   <li>выбирает безопасное расширение по формату</li>
     *   <li>создает директорию пользователя</li>
     *   <li>генерирует случайное имя файла</li>
     *   <li>сохраняет файл</li>
     *   <li>возвращает публичный URL</li>
     * </ol>
     * </p>
     *
     * @param file загружаемый файл аватара
     * @param userId идентификатор пользователя
     * @return публичный URL сохраненного файла
     */
    public String storeAvatar(MultipartFile file, UUID userId) {

        // Отдельно валидируем userId,
        // чтобы не строить каталоги по null и не получать размытые ошибки ниже.
        UUID validatedUserId = requireUserId(userId);

        // Базовая защита от пустого или отсутствующего файла.
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Файл аватарки не передан");
        }

        final ImageInfo info;
        try {

            // Выполняем проверки размера, MIME-типа и сигнатуры архива.
            validateFile(file);

            // Читаем фактические характеристики изображения.
            info = readImageInfo(file);
        } catch (IllegalArgumentException validationError) {
            log.warn(
                    "Avatar upload rejected: userId={}, reason={}, contentType={}, sizeBytes={}",
                    validatedUserId,
                    validationError.getMessage(),
                    file.getContentType(),
                    file.getSize()
            );
            throw validationError;
        }

        // Подбираем расширение по реально распознанному формату.
        String extension = FORMAT_TO_EXTENSION.get(info.format());
        if (extension == null) {
            throw new IllegalStateException("Не удалось определить безопасное расширение аватара");
        }

        // Формируем персональную директорию пользователя.
        Path userDirectory = storageLocation.resolve(validatedUserId.toString());
        try {

            // Гарантируем, что директория пользователя существует.
            Files.createDirectories(userDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось подготовить каталог пользователя", e);
        }

        // Генерируем безопасное имя файла независимо от оригинального имени пользователя.
        String fileName = UUID.randomUUID() + extension;

        // Формируем путь назначения и нормализуем его.
        Path target = userDirectory.resolve(fileName).normalize();

        // Защита от выхода за пределы разрешенного каталога.
        if (!target.startsWith(storageLocation)) {
            throw new IllegalStateException("Обнаружена попытка записи файла вне разрешённого каталога");
        }

        try (InputStream inputStream = file.getInputStream()) {

            // Копируем содержимое файла в хранилище.
            Files.copy(inputStream, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Avatar upload failed during filesystem write: userId={}, target={}", validatedUserId, target, e);
            throw new IllegalStateException("Не удалось сохранить файл аватарки", e);
        }

        log.info(
                "Avatar stored successfully: userId={}, fileName={}, format={}, width={}, height={}",
                validatedUserId,
                fileName,
                info.format(),
                info.width(),
                info.height()
        );

        // После успешной записи очищаем старые файлы этого пользователя,
        // чтобы в каталоге оставался только актуальный аватар.
        cleanupStaleAvatars(userDirectory, target, validatedUserId);

        // Возвращаем URL, по которому файл позже можно будет запросить извне.
        return buildPublicUrl(validatedUserId, fileName);
    }

    /**
     * Удаляет все сохранённые файлы аватара конкретного пользователя.
     *
     * <p>Операция идемпотентна: отсутствие каталога или файлов не считается ошибкой.</p>
     *
     * @param userId идентификатор пользователя
     */
    public void deleteAllAvatars(UUID userId) {
        UUID validatedUserId = requireUserId(userId);
        Path userDirectory = storageLocation.resolve(validatedUserId.toString()).normalize();

        if (!userDirectory.startsWith(storageLocation)) {
            throw new IllegalStateException("Обнаружена попытка удаления файлов вне разрешённого каталога");
        }

        if (!Files.exists(userDirectory)) {
            return;
        }

        List<Path> avatarFiles;
        try (Stream<Path> files = Files.list(userDirectory)) {
            avatarFiles = files
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать каталог аватаров пользователя", e);
        }

        try {
            for (Path avatarFile : avatarFiles) {
                Files.deleteIfExists(avatarFile);
            }
            deleteUserDirectoryIfEmpty(userDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось удалить файлы аватарки", e);
        }

        log.info("Avatar files deleted: userId={}, deletedCount={}", validatedUserId, avatarFiles.size());
    }

    /**
     * Загружает сохраненный файл аватара пользователя.
     *
     * <p>Что делает:
     * <ol>
     *   <li>валидирует userId и fileName</li>
     *   <li>формирует безопасный путь к файлу</li>
     *   <li>проверяет, что файл существует и это обычный файл</li>
     *   <li>создает Resource для выдачи наружу</li>
     *   <li>пытается определить contentType</li>
     * </ol>
     * </p>
     *
     * @param userId идентификатор пользователя
     * @param fileName имя файла аватара
     * @return объект AvatarFile с resource и contentType
     */
    public AvatarFile loadAvatar(UUID userId, String fileName) {

        // Проверяем наличие userId.
        if (userId == null) {
            throw new IllegalArgumentException("Не задан идентификатор пользователя");
        }

        // Проверяем, что имя файла не пустое.
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Не указано имя файла");
        }

        // Формируем директорию пользователя.
        Path userDirectory = storageLocation.resolve(userId.toString()).normalize();

        // Берем только имя файла без пользовательских попыток подложить путь.
        Path target = userDirectory.resolve(Paths.get(fileName).getFileName()).normalize();

        // Проверяем, что итоговый путь действительно остаётся
        // внутри директории конкретного пользователя и внутри общего storage root.
        if (!target.startsWith(userDirectory) || !target.startsWith(storageLocation)) {
            throw new IllegalArgumentException("Попытка доступа вне каталога аватаров");
        }

        // Проверяем наличие файла и что это именно обычный файл, а не директория или symlink.
        if (!Files.exists(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Аватар не найден");
        }

        try {

            // Оборачиваем путь в Spring Resource.
            Resource resource = new UrlResource(target.toUri());

            // Проверяем, что ресурс доступен для чтения.
            if (!resource.exists() || !resource.isReadable()) {
                throw new IllegalArgumentException("Не удалось прочитать файл аватара");
            }

            // Пытаемся определить content-type средствами файловой системы/OS.
            // Если ОС не смогла определить тип, просто используем null,
            // а controller уже поставит безопасный APPLICATION_OCTET_STREAM fallback.
            String contentType = null;
            try {
                contentType = Files.probeContentType(target);
            } catch (IOException probeError) {
                log.warn("Не удалось определить content-type аватара по пути {}", target);
            }

            return new AvatarFile(resource, contentType);
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("Некорректный путь к файлу", e);
        }
    }

    /**
     * Выполняет базовую валидацию загруженного файла.
     *
     * <p>Проверяются:
     * <ul>
     *   <li>размер файла</li>
     *   <li>MIME-тип файла</li>
     *   <li>отсутствие сигнатуры распространенных архивов</li>
     * </ul>
     * </p>
     *
     * @param file загружаемый файл
     */
    private void validateFile(MultipartFile file) {

        // Ограничение по размеру файла.
        if (file.getSize() > maxFileSizeBytes) {
            throw new IllegalArgumentException("Размер файла превышает допустимый предел");
        }

        // Проверка MIME-типа, который сообщил клиент / multipart resolver.
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Недопустимый тип файла");
        }

        // Дополнительная защита от загрузки архивов под видом картинки.
        checkForArchiveSignature(file);
    }

    /**
     * Проверяет начало файла на сигнатуры распространенных архивов.
     *
     * <p>Это дополнительный защитный слой против загрузки файлов,
     * которые не должны приниматься как изображения.</p>
     *
     * @param file загружаемый файл
     */
    private void checkForArchiveSignature(MultipartFile file) {

        // Буфер для чтения первых байтов файла.
        byte[] signature = new byte[ARCHIVE_SIGNATURE_BYTES];

        try (InputStream inputStream = file.getInputStream()) {
            int readBytes = inputStream.read(signature);

            // Если ничего не прочитали — файл фактически пуст.
            if (readBytes == -1) {
                throw new IllegalArgumentException("Файл аватарки пуст");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось проверить файл", e);
        }

        // Проверка на распространённые форматы архивов (zip/gzip/7z/rar)
        if (isZip(signature) || isGzip(signature) || is7z(signature) || isRar(signature)) {
            throw new IllegalArgumentException("Запрещено загружать архивы в качестве аватарки");
        }
    }

    /**
     * Проверяет, похож ли заголовок файла на ZIP-архив.
     *
     * @param header первые байты файла
     * @return true, если сигнатура похожа на ZIP
     */
    private boolean isZip(byte[] header) {
        return header[0] == 'P' && header[1] == 'K';
    }

    /**
     * Проверяет, похож ли заголовок файла на GZIP-архив.
     *
     * @param header первые байты файла
     * @return true, если сигнатура похожа на GZIP
     */
    private boolean isGzip(byte[] header) {
        return (header[0] & 0xFF) == 0x1F && (header[1] & 0xFF) == 0x8B;
    }

    /**
     * Проверяет, похож ли заголовок файла на 7z-архив.
     *
     * @param header первые байты файла
     * @return true, если сигнатура похожа на 7z
     */
    private boolean is7z(byte[] header) {
        return header[0] == '7' && header[1] == 'z' && header[2] == 0xBC && header[3] == 0xAF;
    }

    /**
     * Проверяет, похож ли заголовок файла на RAR-архив.
     *
     * @param header первые байты файла
     * @return true, если сигнатура похожа на RAR
     */
    private boolean isRar(byte[] header) {
        return header[0] == 'R' && header[1] == 'a' && header[2] == 'r';
    }

    /**
     * Читает информацию об изображении без полного декодирования всего файла в память.
     *
     * <p>Что проверяется:
     * <ul>
     *   <li>что файл читается как изображение</li>
     *   <li>что у него корректные width/height</li>
     *   <li>что размеры не превышают лимиты</li>
     *   <li>что формат входит в список поддерживаемых</li>
     * </ul>
     * </p>
     *
     * @param file загружаемый файл
     * @return информация об изображении: ширина, высота, формат
     */
    private ImageInfo readImageInfo(MultipartFile file) {
        try (ImageInputStream imageInputStream = ImageIO.createImageInputStream(file.getInputStream())) {

            // Если поток изображения создать не удалось — файл нельзя обработать как изображение.
            if (imageInputStream == null) {
                throw new IllegalArgumentException("Не удалось прочитать файл аватарки");
            }

            // Получаем доступные ImageReader'ы для входного потока.
            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInputStream);

            // Если reader не найден — файл не является поддерживаемым изображением.
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Файл не является поддерживаемым изображением");
            }

            // Берем первый найденный reader.
            ImageReader reader = readers.next();
            try {

                // Привязываем поток к reader'у.
                reader.setInput(imageInputStream);

                // Читаем размеры первого кадра/страницы изображения.
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);

                // Защита от поврежденного или некорректного изображения.
                if (width <= 0 || height <= 0) {
                    throw new IllegalArgumentException("Файл аватарки повреждён");
                }

                // Ограничение по максимальным размерам и общему количеству пикселей.
                if (width > maxWidth || height > maxHeight || (long) width * height > maxTotalPixels) {
                    throw new IllegalArgumentException("Изображение слишком большое");
                }

                // Получаем имя формата, которое распознал ImageIO.
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);

                // Разрешаем только форматы, для которых явно знаем расширение.
                if (!FORMAT_TO_EXTENSION.containsKey(format)) {
                    throw new IllegalArgumentException("Неподдерживаемый формат изображения");
                }

                return new ImageInfo(width, height, format);
            } finally {

                // Явно освобождаем ресурсы reader'а.
                reader.dispose();
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Не удалось обработать файл изображения", e);
        }
    }

    /**
     * Строит публичный URL до сохраненного файла аватара.
     *
     * <p>Текущая реализация фактически одинаково работает
     * и для абсолютного URL, и для относительного пути.</p>
     *
     * @param userId идентификатор пользователя
     * @param fileName имя сохраненного файла
     * @return публичный URL/путь до файла
     */
    private String buildPublicUrl(UUID userId, String fileName) {
        return publicBaseUrl + "/" + userId + "/" + fileName;
    }

    /**
     * Удаляет все предыдущие файлы аватара пользователя, кроме только что сохранённого.
     */
    private void cleanupStaleAvatars(Path userDirectory, Path currentAvatar, UUID userId) {
        List<Path> staleFiles;
        try (Stream<Path> files = Files.list(userDirectory)) {
            staleFiles = files
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !path.equals(currentAvatar))
                    .toList();
        } catch (IOException e) {
            log.warn("Не удалось прочитать каталог аватаров для cleanup: userId={}, path={}", userId, userDirectory, e);
            return;
        }

        if (staleFiles.isEmpty()) {
            return;
        }

        for (Path staleFile : staleFiles) {
            try {
                Files.deleteIfExists(staleFile);
            } catch (IOException e) {
                log.warn("Не удалось удалить старый файл аватара: userId={}, path={}", userId, staleFile, e);
            }
        }
    }

    /**
     * Удаляет пользовательский каталог, если после cleanup он остался пустым.
     */
    private void deleteUserDirectoryIfEmpty(Path userDirectory) throws IOException {
        try (Stream<Path> files = Files.list(userDirectory)) {
            if (files.findAny().isEmpty()) {
                Files.deleteIfExists(userDirectory);
            }
        }
    }

    /**
     * Создает карту соответствия "формат изображения -> расширение файла".
     *
     * <p>Карта используется при сохранении файла, чтобы назначать расширение
     * по реально определенному формату, а не по имени исходного файла.</p>
     *
     * @return map с форматами и расширениями
     */
    private static Map<String, String> createFormatExtensionMap() {

        // Создаем изменяемую карту и заполняем ее поддерживаемыми значениями.
        Map<String, String> map = new HashMap<>();
        map.put("png", FILE_EXTENSION_PNG);
        map.put("jpeg", FILE_EXTENSION_JPG);
        map.put("jpg", FILE_EXTENSION_JPG);
        return map;
    }

    /**
     * Проверяет, что userId пользователя действительно передан.
     */
    private UUID requireUserId(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Не задан идентификатор пользователя");
        }
        return userId;
    }

    /**
     * DTO-обертка для возвращаемого файла аватара.
     *
     * <p>Содержит:
     * <ul>
     *   <li>Spring Resource — сам файл для чтения/стриминга</li>
     *   <li>contentType — MIME-тип файла</li>
     * </ul>
     * </p>
     *
     * @param resource ресурс файла
     * @param contentType MIME-тип файла
     */
    public record AvatarFile(Resource resource, String contentType) { }

    /**
     * Внутренний DTO с информацией об изображении.
     *
     * <p>Используется только внутри сервиса после анализа файла через ImageIO.</p>
     *
     * @param width ширина изображения
     * @param height высота изображения
     * @param format распознанный формат изображения
     */
    private record ImageInfo(int width, int height, String format) { }
}
