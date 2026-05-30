package com.flexikanban.userservice.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Вспомогательный класс для работы с непрозрачными одноразовыми токенами.
 *
 * <p>Нужен в двух сценариях:
 * <ul>
 *   <li>генерация новых случайных токенов для cookie и email-ссылок</li>
 *   <li>получение SHA-256 hash, который безопасно хранить в БД вместо сырого секрета</li>
 * </ul>
 * </p>
 *
 * <p>Класс сделан статическим, потому что здесь нет состояния бизнес-домена:
 * он просто предоставляет однообразные криптографические операции.</p>
 */
public final class OpaqueTokenSupport {

    /**
     * Размер случайного токена по умолчанию в байтах.
     *
     * <p>32 байта = 256 бит энтропии, что достаточно для enterprise-сценариев
     * refresh/confirmation token без опоры на предсказуемые UUID-форматы.</p>
     */
    public static final int DEFAULT_TOKEN_BYTE_LENGTH = 32;

    /**
     * Длина SHA-256 hash в hex-представлении.
     *
     * <p>Это помогает не размазывать "магическое" число 64 по моделям и схеме.</p>
     */
    public static final int SHA_256_HEX_LENGTH = 64;

    /**
     * Генератор криптографически стойких случайных чисел.
     */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * URL-safe Base64 без padding.
     *
     * <p>Такой формат удобно использовать:
     * <ul>
     *   <li>в cookie</li>
     *   <li>в query-параметрах email-ссылок</li>
     *   <li>в логах и конфигурации без экранирования спецсимволов</li>
     * </ul>
     * </p>
     */
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private OpaqueTokenSupport() {
    }

    /**
     * Генерирует новый непрозрачный токен из случайных байтов.
     *
     * @param byteLength сколько случайных байтов нужно сгенерировать
     * @return URL-safe Base64 токен без символов "=" на конце
     */
    public static String generateUrlSafeToken(int byteLength) {
        if (byteLength <= 0) {
            throw new IllegalArgumentException("Длина токена в байтах должна быть положительной");
        }

        // Сначала получаем криптографически случайные байты,
        // а затем кодируем их в формат, удобный для HTTP/cookie/email.
        byte[] randomBytes = new byte[byteLength];
        SECURE_RANDOM.nextBytes(randomBytes);
        return BASE64_URL_ENCODER.encodeToString(randomBytes);
    }

    /**
     * Строит SHA-256 hash для уже нормализованного сырого токена.
     *
     * @param rawTokenNormalized сырой токен без внешних пробелов
     * @return hex-строка длиной {@link #SHA_256_HEX_LENGTH}
     */
    public static String sha256Hex(String rawTokenNormalized) {
        if (rawTokenNormalized == null) {
            throw new IllegalArgumentException("Сырой токен для hash не должен быть null");
        }
        if (rawTokenNormalized.isBlank()) {
            throw new IllegalArgumentException("Сырой токен для hash не должен быть пустым");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawTokenNormalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Алгоритм SHA-256 недоступен в JVM", ex);
        }
    }

    /**
     * Проверяет, что строка действительно похожа на SHA-256 hash в hex-формате.
     *
     * @param value проверяемое значение
     * @return true, если длина и символы соответствуют ожидаемому формату
     */
    public static boolean isSha256Hex(String value) {
        if (value == null || value.length() != SHA_256_HEX_LENGTH) {
            return false;
        }

        for (int i = 0; i < value.length(); i++) {
            char currentChar = value.charAt(i);
            boolean isDigit = currentChar >= '0' && currentChar <= '9';
            boolean isLowerHexLetter = currentChar >= 'a' && currentChar <= 'f';
            if (!isDigit && !isLowerHexLetter) {
                return false;
            }
        }
        return true;
    }
}
