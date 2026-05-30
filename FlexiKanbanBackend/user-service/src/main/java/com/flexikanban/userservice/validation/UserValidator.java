package com.flexikanban.userservice.validation;

import com.flexikanban.userservice.model.AppUser;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Утилитный класс для валидации пользовательских данных.
 *
 * <p>Этот класс содержит набор статических методов, которые проверяют
 * корректность входных данных, связанных с пользователем:</p>
 * <ul>
 *   <li>имя пользователя;</li>
 *   <li>email;</li>
 *   <li>URL изображения/аватарки;</li>
 *   <li>пароль;</li>
 *   <li>объект нового пользователя перед регистрацией.</li>
 * </ul>
 *
 * <p>Класс не хранит состояние и не требует создания экземпляра.
 * Его задача — централизованно обеспечить базовую бизнес-валидацию
 * до сохранения данных или выполнения дальнейшей логики.</p>
 *
 * <p>Важно:</p>
 * <ul>
 *   <li>валидация здесь выполняется через выброс {@link IllegalArgumentException};</li>
 *   <li>проверки носят прикладной характер, а не полноценный RFC/URI-анализ;</li>
 * </ul>
 */
public final class UserValidator {

    /**
     * Минимальная длина имени пользователя.
     */
    private static final int MIN_NAME_LENGTH = 2;

    /**
     * Максимальная длина имени пользователя.
     */
    private static final int MAX_NAME_LENGTH = 50;

    /**
     * Верхняя граница длины email по широко используемому прикладному контракту.
     */
    private static final int MAX_EMAIL_LENGTH = 320;

    /**
     * Максимально допустимая длина URL аватарки.
     */
    private static final int MAX_IMAGE_URL_LENGTH = 500;

    /**
     * Минимальная длина пароля.
     */
    private static final int MIN_PASSWORD_LENGTH = 8;

    /**
     * Максимальная длина пароля.
     */
    private static final int MAX_PASSWORD_LENGTH = 100;

    /**
     * Шаблон допустимых символов имени.
     *
     * <p>Добавлены символы Ё/ё, чтобы правило не отрезало часть обычных
     * русскоязычных имен.</p>
     */
    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Zа-яА-ЯёЁ0-9_\\-\\s]+$");

    /**
     * Локальная часть email.
     *
     * <p>Здесь оставляем предсказуемый ASCII-контракт без quoted local-part,
     * чтобы одинаковое поведение сохранялось в DTO, service и persistence-слое.</p>
     */
    private static final Pattern EMAIL_LOCAL_PART_PATTERN = Pattern.compile(
            "^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*$"
    );

    /**
     * Один DNS-label доменной части email.
     */
    private static final Pattern EMAIL_DOMAIN_LABEL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$"
    );

    /**
     * Разрешенные расширения ссылок на изображения.
     */
    private static final Set<String> SUPPORTED_IMAGE_EXTENSIONS = Set.of(".png", ".jpg", ".jpeg", ".webp");

    /**
     * В пароле должна быть хотя бы одна заглавная буква.
     */
    private static final Pattern PASSWORD_UPPERCASE_PATTERN = Pattern.compile(".*[A-ZА-ЯЁ].*");

    /**
     * В пароле должна быть хотя бы одна цифра.
     */
    private static final Pattern PASSWORD_DIGIT_PATTERN = Pattern.compile(".*[0-9].*");

    /**
     * В пароле должна быть хотя бы одна строчная буква.
     *
     * <p>Здесь разрешаем и латиницу, и кириллицу, чтобы не было внутренне
     * противоречивого правила "кириллица сверху можно, снизу нельзя".</p>
     */
    private static final Pattern PASSWORD_LOWERCASE_PATTERN = Pattern.compile(".*[a-zа-яё].*");

    /**
     * Утилитный класс не должен создаваться вручную.
     */
    private UserValidator() {
        throw new AssertionError("Экземпляр утилитного класса создавать не нужно");
    }

    /**
     * Проверяет корректность имени пользователя.
     *
     * <p>Проверяются следующие условия:</p>
     * <ul>
     *   <li>имя не должно быть null;</li>
     *   <li>имя не должно быть пустым или состоять только из пробелов;</li>
     *   <li>длина имени должна быть от 2 до 50 символов;</li>
     *   <li>имя может содержать только латинские/кириллические буквы,
     *       цифры, пробел, символ подчеркивания и дефис.</li>
     * </ul>
     *
     * @param name имя пользователя для проверки
     * @throws IllegalArgumentException если имя пустое, слишком короткое, слишком длинное
     *                                  или содержит недопустимые символы
     */
    public static void validateName(String name) {

        // Проверяем, что имя вообще передано и не состоит только из пробелов.
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Имя не может быть пустым");
        }

        // Проверяем длину имени в допустимых границах.
        if (name.length() < MIN_NAME_LENGTH || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Имя должно быть от 2 до 50 символов");
        }

        // Проверяем набор допустимых символов.
        // Разрешены:
        // - латинские буквы a-z / A-Z
        // - кириллические буквы а-я / А-Я
        // - отдельные буквы Ё / ё
        // - цифры 0-9
        // - символ подчеркивания _
        // - дефис -
        // - пробел
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException("Имя содержит недопустимые символы");
        }
    }

    /**
     * Проверяет корректность email.
     *
     * <p>Проверка прикладная: она отсекает очевидно битые значения,
     * поддерживает IDN-домены и не пускает строковый мусор,
     * но сознательно не реализует всю экзотику RFC 5322 / SMTPUTF8.</p>
     *
     * <p>Проверяются следующие условия:</p>
     * <ul>
     *   <li>email не должен быть null;</li>
     *   <li>строка должна содержать символ {@code @};</li>
     *   <li>локальная часть email должна содержать допустимый набор символов.</li>
     * </ul>
     *
     * @param email email-адрес для проверки
     * @throws IllegalArgumentException если email отсутствует или не проходит регулярную проверку
     */
    public static void validateEmail(String email) {

        // Сначала нормализуем очевидный мусор: null, пустые строки и лишние пробелы по краям.
        String normalizedEmail = normalizeRequiredText(email, "Неверный email");

        // Ограничиваем длину заранее, чтобы не проталкивать в систему заведомо ненормальный ввод.
        if (normalizedEmail.length() > MAX_EMAIL_LENGTH) {
            throw new IllegalArgumentException("Неверный email");
        }

        int atIndex = normalizedEmail.indexOf('@');
        int lastAtIndex = normalizedEmail.lastIndexOf('@');

        // Email обязан содержать ровно один символ '@', не в начале и не в конце.
        if (atIndex <= 0 || atIndex != lastAtIndex || atIndex == normalizedEmail.length() - 1) {
            throw new IllegalArgumentException("Неверный email");
        }

        String localPart = normalizedEmail.substring(0, atIndex);
        String domainPart = normalizedEmail.substring(atIndex + 1);

        if (!EMAIL_LOCAL_PART_PATTERN.matcher(localPart).matches()) {
            throw new IllegalArgumentException("Неверный email");
        }

        validateEmailDomain(domainPart);
    }

    /**
     * Проверяет корректность URL аватарки/изображения.
     *
     * <p>Проверяются следующие условия:</p>
     * <ul>
     *   <li>URL не должен быть null;</li>
     *   <li>длина URL не должна превышать 500 символов;</li>
     *   <li>URL должен начинаться с {@code http};</li>
     *   <li>URL должен заканчиваться на одно из разрешенных расширений:
     *       {@code .png}, {@code .jpg}, {@code .jpeg}, {@code .webp}.</li>
     * </ul>
     *
     * <p>Проверка разбирает URL через {@link URI}, пропускает только
     * схемы {@code http/https}, требует реальный host и смотрит расширение
     * именно в path, не ломаясь на query-параметрах.</p>
     *
     * @param url URL изображения для проверки
     * @throws IllegalArgumentException если URL отсутствует, слишком длинный
     *                                  или не соответствует ожидаемому шаблону
     */
    public static void validateImageUrl(String url) {

        // Проверяем обязательность значения и ограничиваем максимально допустимую длину.
        String normalizedUrl = normalizeRequiredText(url, "Некорректный URL аватарки");
        if (normalizedUrl.length() > MAX_IMAGE_URL_LENGTH) {
            throw new IllegalArgumentException("Некорректный URL аватарки");
        }

        URI imageUri;

        // Разбираем URL штатным parser-ом, чтобы не принимать строки вида "httpbadvalue".
        try {
            imageUri = new URI(normalizedUrl);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Некорректный URL аватарки");
        }

        String scheme = imageUri.getScheme();
        String host = imageUri.getHost();
        String path = imageUri.getPath();

        // Валидируем:
        // 1) схему только http/https;
        // 2) наличие хоста;
        // 3) отсутствие user-info, чтобы URL не скрывал логины/пароли;
        // 4) корректное расширение именно в path, а не во всей строке.
        if (scheme == null
                || host == null
                || host.isBlank()
                || imageUri.getUserInfo() != null
                || path == null
                || path.isBlank()
                || !hasSupportedImageExtension(path)) {
            throw new IllegalArgumentException("Некорректный URL аватарки");
        }

        String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(normalizedScheme) && !"https".equals(normalizedScheme)) {
            throw new IllegalArgumentException("Некорректный URL аватарки");
        }
    }

    /**
     * Проверяет корректность пароля.
     *
     * <p>Текущие требования к паролю:</p>
     * <ul>
     *   <li>пароль не должен быть null;</li>
     *   <li>длина должна быть от 8 до 100 символов;</li>
     *   <li>должна быть хотя бы одна заглавная буква
     *       (латиница или кириллица);</li>
     *   <li>должна быть хотя бы одна цифра;</li>
     *   <li>должна быть хотя бы одна строчная буква
     *       (латиница или кириллица).</li>
     * </ul>
     *
     * @param password пароль для проверки
     * @throws IllegalArgumentException если пароль не соответствует одному из требований
     */
    public static void validatePassword(String password) {

        // Проверяем длину пароля и обязательность значения.
        if (password == null || password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Пароль должен быть от 8 до 100 символов");
        }

        // Проверяем наличие хотя бы одной заглавной буквы.
        // Здесь разрешены и латинские, и кириллические заглавные символы.
        if (!PASSWORD_UPPERCASE_PATTERN.matcher(password).matches()) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну заглавную букву");
        }

        // Проверяем наличие хотя бы одной цифры.
        if (!PASSWORD_DIGIT_PATTERN.matcher(password).matches()) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну цифру");
        }

        // Проверяем наличие хотя бы одной строчной буквы.
        // В актуальной реализации принимаются и латинские, и кириллические строчные символы.
        if (!PASSWORD_LOWERCASE_PATTERN.matcher(password).matches()) {
            throw new IllegalArgumentException("Пароль должен содержать хотя бы одну строчную букву");
        }
    }

    /**
     * Проверяет корректность нового пользователя перед регистрацией/сохранением.
     *
     * <p>Метод выполняет составную валидацию объекта {@link AppUser}:</p>
     * <ul>
     *   <li>проверяет имя пользователя;</li>
     *   <li>убеждается, что у пользователя есть объект {@code Who};</li>
     *   <li>убеждается, что в {@code Who} указан email;</li>
     *   <li>проверяет корректность email.</li>
     * </ul>
     *
     * <p>Метод не проверяет пароль напрямую, потому что пароль может
     * устанавливаться отдельно через другие сервисы и сущности
     * (например, через {@code DataSecret}).</p>
     *
     * @param user новый пользователь для комплексной проверки
     * @throws IllegalArgumentException если имя, email или связанные данные некорректны
     */
    public static void validateNewUser(AppUser user) {

        // Отдаем понятную прикладную ошибку, а не скрытый NullPointerException.
        if (user == null) {
            throw new IllegalArgumentException("Пользователь обязателен");
        }

        // Сначала валидируем имя пользователя.
        validateName(user.getName());

        // Проверяем, что у пользователя существует связанная сущность Who
        // и что в ней указан email.
        if (user.getWho() == null || user.getWho().getEmail() == null) {
            throw new IllegalArgumentException("Email обязателен");
        }

        // Валидируем сам email.
        validateEmail(user.getWho().getEmail());
    }

    /**
     * Проверяет и нормализует обязательный текстовый ввод.
     *
     * <p>Метод не меняет смысл значения, а лишь убирает крайние пробелы и
     * отсеивает пустые строки.</p>
     */
    private static String normalizeRequiredText(String value, String errorMessage) {
        if (value == null) {
            throw new IllegalArgumentException(errorMessage);
        }

        String normalizedValue = value.trim();
        if (normalizedValue.isEmpty()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalizedValue;
    }

    /**
     * Проверяет доменную часть email после символа '@'.
     */
    private static void validateEmailDomain(String domainPart) {
        String asciiDomain;

        // Приводим домен к ASCII, чтобы поддерживать IDN-домены вроде пример.рф
        // и при этом хранить дальнейшую проверку в одном контролируемом формате.
        try {
            asciiDomain = IDN.toASCII(domainPart, IDN.USE_STD3_ASCII_RULES);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Неверный email");
        }

        if (asciiDomain.isBlank()
                || asciiDomain.length() > 253
                || asciiDomain.startsWith(".")
                || asciiDomain.endsWith(".")
                || asciiDomain.contains("..")) {
            throw new IllegalArgumentException("Неверный email");
        }

        for (String label : asciiDomain.split("\\.")) {
            if (!EMAIL_DOMAIN_LABEL_PATTERN.matcher(label).matches()) {
                throw new IllegalArgumentException("Неверный email");
            }
        }
    }

    /**
     * Проверяет, оканчивается ли путь одним из разрешенных расширений изображения.
     */
    private static boolean hasSupportedImageExtension(String path) {
        String normalizedPath = path.toLowerCase(Locale.ROOT);
        return SUPPORTED_IMAGE_EXTENSIONS.stream().anyMatch(normalizedPath::endsWith);
    }
}
