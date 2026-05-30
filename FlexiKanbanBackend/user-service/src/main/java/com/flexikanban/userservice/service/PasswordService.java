package com.flexikanban.userservice.service;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.DataSecret;
import com.flexikanban.userservice.validation.UserValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Сервис для работы с паролями пользователя.
 *
 * <p>Назначение сервиса:
 * централизованно выполнять операции, связанные с установкой,
 * временной генерацией и подготовкой паролей к сохранению.</p>
 *
 * <p>Что делает этот класс:
 * <ul>
 *   <li>валидирует новый пароль пользователя</li>
 *   <li>генерирует соль</li>
 *   <li>комбинирует соль и пароль перед хешированием</li>
 *   <li>хеширует пароль через PasswordEncoder</li>
 *   <li>обеспечивает наличие связанной сущности DataSecret</li>
 *   <li>умеет генерировать временный пароль</li>
 * </ul>
 * </p>
 */
@Service
@RequiredArgsConstructor
public class PasswordService {

    /**
     * Криптографически стойкий генератор случайных чисел.
     *
     * <p>Держим его как общий singleton,
     * чтобы не создавать новый объект под каждую операцию.</p>
     */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * Длина соли в байтах.
     */
    private static final int SALT_LENGTH_BYTES = 16;

    /**
     * Длина временного пароля.
     */
    private static final int TEMP_PASSWORD_LENGTH = 10;

    /**
     * Наборы допустимых символов для временного пароля.
     *
     * <p>Мы явно разделяем их по группам,
     * чтобы гарантировать наличие букв разного регистра и цифры.</p>
     */
    private static final String UPPERCASE_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String LOWERCASE_CHARACTERS = "abcdefghijklmnopqrstuvwxyz";
    private static final String DIGIT_CHARACTERS = "0123456789";
    private static final String TEMP_PASSWORD_CHARACTERS =
            UPPERCASE_CHARACTERS + LOWERCASE_CHARACTERS + DIGIT_CHARACTERS;

    /**
     * Base64 encoder для соли.
     */
    private static final Base64.Encoder BASE64_ENCODER = Base64.getEncoder();

    /**
     * Компонент Spring Security для хеширования паролей.
     *
     * <p>Ожидается, что сюда будет внедрен корректно настроенный PasswordEncoder</p>
     *
     * <p>На вход он получает уже "подсоленную" строку
     * вида salt + rawPassword.</p>
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Устанавливает новый постоянный пароль пользователю.
     *
     * <p>Типичный сценарий использования:
     * <ul>
     *   <li>регистрация нового пользователя</li>
     *   <li>смена пароля в профиле</li>
     *   <li>сброс пароля через подтвержденную процедуру восстановления</li>
     * </ul>
     * </p>
     *
     * <p>Алгоритм работы:
     * <ol>
     *   <li>валидирует пароль через UserValidator</li>
     *   <li>генерирует новую соль</li>
     *   <li>объединяет соль и исходный пароль</li>
     *   <li>хеширует результат через PasswordEncoder</li>
     *   <li>создает или получает DataSecret</li>
     *   <li>сохраняет соль и хеш пароля в DataSecret</li>
     * </ol>
     * </p>
     *
     * @param user пользователь, для которого устанавливается пароль
     * @param rawPassword исходный пароль в открытом виде
     */
    public void setNewPassword(AppUser user, String rawPassword) {

        // Сначала проверяем обязательные входные данные,
        // чтобы ниже не получить размытые NullPointerException.
        AppUser validatedUser = requireUser(user);
        String normalizedPassword = requireNonBlankPassword(rawPassword, "Новый пароль не должен быть пустым");

        // Валидируем пароль по бизнес-правилам:
        // длина, сложность, допустимые символы и т.д.
        UserValidator.validatePassword(normalizedPassword);

        // Делегируем общую криптографическую часть в один helper,
        // чтобы логика записи соли/хеша не расходилась между разными сценариями.
        storePasswordHash(validatedUser, normalizedPassword);
    }

    /**
     * Устанавливает временный пароль пользователю.
     *
     * <p>Типичный сценарий:
     * администратор или процедура восстановления генерирует временный пароль,
     * который пользователь затем должен сменить.</p>
     *
     * <p>Отличие от setNewPassword(...):
     * в текущей реализации здесь НЕ вызывается UserValidator.validatePassword(...),
     * то есть временный пароль сохраняется без общей валидации пользовательского пароля.</p>
     *
     * @param user пользователь, которому устанавливается временный пароль
     * @param rawPassword временный пароль в открытом виде
     */
    public void setTemporaryPassword(AppUser user, String rawPassword) {

        // Для временного пароля мы не требуем полного набора правил UserValidator,
        // но пустое значение всё равно запрещаем.
        AppUser validatedUser = requireUser(user);
        String normalizedPassword = requireNonBlankPassword(rawPassword, "Временный пароль не должен быть пустым");

        storePasswordHash(validatedUser, normalizedPassword);
    }

    /**
     * Генерирует случайную соль для пароля.
     *
     * <p>Как работает:
     * <ul>
     *   <li>создается криптографически стойкий генератор SecureRandom</li>
     *   <li>генерируется массив случайных байт длиной 16 байт</li>
     *   <li>результат кодируется в Base64 для удобного текстового хранения</li>
     * </ul>
     * </p>
     *
     * @return строковое представление соли в Base64
     */
    public String generateSalt() {

        // 16 байт = 128 бит энтропии для соли.
        byte[] saltBytes = new byte[SALT_LENGTH_BYTES];

        // Заполняем массив криптографически случайными байтами.
        SECURE_RANDOM.nextBytes(saltBytes);

        // Кодируем в Base64, чтобы было удобно хранить в строковом поле БД.
        return BASE64_ENCODER.encodeToString(saltBytes);
    }

    /**
     * Генерирует временный пароль.
     *
     * <p>Текущая реализация:
     * <ul>
     *   <li>использует набор букв латиницы верхнего/нижнего регистра и цифры</li>
     *   <li>длина пароля фиксирована: 10 символов</li>
     *   <li>символы выбираются случайно</li>
     * </ul>
     * </p>
     *
     * @return сгенерированный временный пароль
     */
    public String generateTemporaryPassword() {

        // Сразу резервируем нужную длину.
        char[] passwordCharacters = new char[TEMP_PASSWORD_LENGTH];

        // Гарантируем хотя бы по одному символу каждого базового класса,
        // чтобы временный пароль не оказался слишком "слабым случайно".
        passwordCharacters[0] = randomCharacter(UPPERCASE_CHARACTERS);
        passwordCharacters[1] = randomCharacter(LOWERCASE_CHARACTERS);
        passwordCharacters[2] = randomCharacter(DIGIT_CHARACTERS);

        // Остальные позиции добираем из общего допустимого набора.
        for (int i = 3; i < passwordCharacters.length; i++) {
            passwordCharacters[i] = randomCharacter(TEMP_PASSWORD_CHARACTERS);
        }

        // Перемешиваем символы, чтобы обязательные классы не были всегда в начале.
        shuffleCharacters(passwordCharacters);

        return new String(passwordCharacters);
    }

    /**
     * Записывает пользователю новую соль и хеш пароля.
     */
    private void storePasswordHash(AppUser user, String rawPassword) {

        // Генерируем новую случайную соль.
        String salt = generateSalt();

        // Формируем итоговую строку для хеширования.
        String saltedPassword = salt + rawPassword;

        // Получаем хеш подготовленной строки.
        String hashedPassword = passwordEncoder.encode(saltedPassword);

        // Убеждаемся, что у пользователя есть связанная сущность DataSecret.
        DataSecret secret = ensureDataSecret(user);

        // Сохраняем соль отдельно.
        secret.setSalt(salt);

        // Сохраняем итоговый хеш пароля.
        secret.setPassword(hashedPassword);
    }

    /**
     * Гарантирует наличие связанной сущности DataSecret у пользователя.
     *
     * <p>Зачем нужен этот метод:
     * пароль и соль хранятся не прямо в AppUser, а в отдельной сущности DataSecret.
     * Поэтому перед записью нужно убедиться, что объект DataSecret существует
     * и корректно связан с пользователем.</p>
     *
     * <p>Логика:
     * <ol>
     *   <li>берем текущий DataSecret у пользователя</li>
     *   <li>если его нет — создаем новый</li>
     *   <li>если DataSecret есть, но связь с AppUser потеряна — восстанавливаем</li>
     *   <li>возвращаем готовый объект</li>
     * </ol>
     * </p>
     *
     * @param user пользователь, для которого нужно получить/создать DataSecret
     * @return существующий или новый DataSecret
     */
    private DataSecret ensureDataSecret(AppUser user) {

        // Получаем текущий DataSecret из пользователя.
        DataSecret secret = user.getDataSecret();

        // Если DataSecret отсутствует — создаем новый объект и двустороннюю связь.
        if (secret == null) {
            secret = new DataSecret();
            secret.setAppUser(user);
            user.setDataSecret(secret);
            return secret;
        }

        // Если объект есть, но внутри него не проставлена обратная ссылка на пользователя —
        // восстанавливаем согласованность связи.
        if (secret.getAppUser() == null) {
            secret.setAppUser(user);
        }

        return secret;
    }

    /**
     * Возвращает случайный символ из допустимого набора.
     */
    private char randomCharacter(String alphabet) {
        int index = SECURE_RANDOM.nextInt(alphabet.length());
        return alphabet.charAt(index);
    }

    /**
     * Перемешивает массив символов алгоритмом Fisher-Yates.
     */
    private void shuffleCharacters(char[] characters) {
        for (int i = characters.length - 1; i > 0; i--) {
            int swapIndex = SECURE_RANDOM.nextInt(i + 1);
            char current = characters[i];
            characters[i] = characters[swapIndex];
            characters[swapIndex] = current;
        }
    }

    /**
     * Проверяет, что пользователь передан в сервис.
     */
    private AppUser requireUser(AppUser user) {
        if (user == null) {
            throw new IllegalArgumentException("Пользователь не должен быть null");
        }
        return user;
    }

    /**
     * Проверяет, что пароль не пустой.
     */
    private String requireNonBlankPassword(String rawPassword, String errorMessage) {
        String password = rawPassword == null ? "" : rawPassword;
        if (password.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return password;
    }
}
