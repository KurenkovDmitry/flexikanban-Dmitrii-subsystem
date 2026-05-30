package com.flexikanban.userservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Конфигурационный класс для настройки механизма хеширования паролей.
 *
 * <p>Главная идея этой конфигурации:
 * не полагаться на неявный дефолт библиотеки,
 * а явно фиксировать стоимость BCrypt через внешнюю конфигурацию.</p>
 */
@Configuration
public class PasswordConfig {

    /**
     * Рекомендуемое значение BCrypt по умолчанию.
     *
     * <p>Это компромисс между безопасностью и нагрузкой для типичного backend-сервиса.</p>
     */
    private static final int DEFAULT_BCRYPT_STRENGTH = 12;

    /**
     * Нижняя граница, ниже которой значение считаем слишком слабым для production-сценария.
     */
    private static final int MIN_BCRYPT_STRENGTH = 10;

    /**
     * Верхняя граница, выше которой сервис можно случайно перегрузить на login/register.
     */
    private static final int MAX_BCRYPT_STRENGTH = 16;

    /**
     * Разделитель списка legacy pepper в конфигурации.
     */
    private static final String PEPPER_LIST_SEPARATOR = ",";

    /**
     * Сила BCrypt из внешней конфигурации.
     */
    @Value("${security.password.strength:12}")
    private int passwordStrength;

    /**
     * Текущий активный pepper для новых хэшей.
     *
     * <p>Если значение пустое, сервис продолжает работать в legacy-режиме без pepper.</p>
     */
    @Value("${security.password.pepper.current:}")
    private String currentPasswordPepper;

    /**
     * Список ранее использовавшихся pepper для мягкой ротации.
     *
     * <p>Формат: строка через запятую. Значения нормализуются trim-ом и удалением дублей.</p>
     */
    @Value("${security.password.pepper.accepted:}")
    private String acceptedPasswordPeppers;

    /**
     * Создаёт PasswordEncoder для всего приложения.
     *
     * <p>Перед созданием encoder-а мы явно валидируем strength,
     * чтобы сервис не стартовал с заведомо плохой security-конфигурацией.</p>
     */
    @Bean
    public PasswordEncoder passwordEncoder() {

        // Проверяем, что strength попадает в заранее согласованный безопасный диапазон.
        if (passwordStrength < MIN_BCRYPT_STRENGTH || passwordStrength > MAX_BCRYPT_STRENGTH) {
            throw new IllegalStateException(
                    "security.password.strength должен быть в диапазоне от "
                            + MIN_BCRYPT_STRENGTH
                            + " до "
                            + MAX_BCRYPT_STRENGTH
                            + ", текущее значение="
                            + passwordStrength
            );
        }

        // Базовый BCrypt оставляем в любом случае:
        // он нужен и для legacy-режима без pepper, и как delegate для pepper-aware режима.
        BCryptPasswordEncoder bcryptPasswordEncoder = new BCryptPasswordEncoder(passwordStrength);

        // Нормализуем текущий pepper и список legacy pepper.
        String normalizedCurrentPepper = normalizePepperValue(currentPasswordPepper);
        List<String> normalizedAcceptedPeppers = parseAcceptedPeppers(acceptedPasswordPeppers);

        // Не позволяем держать legacy-список без активного pepper:
        // это создаёт неясный режим, в котором новые хэши уже не защищены pepper,
        // а старые всё ещё от него зависят.
        if (normalizedCurrentPepper.isEmpty() && !normalizedAcceptedPeppers.isEmpty()) {
            throw new IllegalStateException(
                    "security.password.pepper.accepted нельзя задавать без security.password.pepper.current"
            );
        }

        // Если активный pepper не задан, оставляем старое поведение без дополнительных преобразований.
        if (normalizedCurrentPepper.isEmpty()) {
            return bcryptPasswordEncoder;
        }

        // Если pepper включён, новые хэши создаются уже с ним,
        // а проверка пароля умеет читать и старые legacy-хэши без pepper.
        return new PepperingPasswordEncoder(
                bcryptPasswordEncoder,
                normalizedCurrentPepper,
                normalizedAcceptedPeppers
        );
    }

    /**
     * Приводит значение pepper к каноническому виду.
     *
     * @param pepper сырое значение из конфигурации
     * @return trim-нутая строка; пустая строка означает "pepper выключен"
     */
    private String normalizePepperValue(String pepper) {
        return pepper == null ? "" : pepper.trim();
    }

    /**
     * Разбирает строку со списком legacy pepper.
     *
     * @param rawAcceptedPeppers строка из конфигурации
     * @return список уникальных непустых pepper в исходном порядке
     */
    private List<String> parseAcceptedPeppers(String rawAcceptedPeppers) {

        // Пустое значение означает, что ротация legacy pepper сейчас не используется.
        String normalizedRawValue = normalizePepperValue(rawAcceptedPeppers);
        if (normalizedRawValue.isEmpty()) {
            return List.of();
        }

        // LinkedHashSet нужен, чтобы убрать дубли и сохранить порядок проверки.
        LinkedHashSet<String> uniquePeppers = new LinkedHashSet<>();
        for (String candidatePepper : normalizedRawValue.split(PEPPER_LIST_SEPARATOR)) {
            String normalizedCandidate = normalizePepperValue(candidatePepper);
            if (!normalizedCandidate.isEmpty()) {
                uniquePeppers.add(normalizedCandidate);
            }
        }
        return List.copyOf(uniquePeppers);
    }

    /**
     * PasswordEncoder-обёртка с поддержкой pepper и мягкого legacy fallback.
     *
     * <p>Контракт класса:</p>
     * <ul>
     *   <li>новые хэши создаются только с активным pepper;</li>
     *   <li>проверка сначала пробует текущий и legacy pepper;</li>
     *   <li>если ни один pepper не подошёл, выполняется fallback на старый hash без pepper;</li>
     *   <li>это позволяет включить pepper без немедленной миграции всех существующих хэшей.</li>
     * </ul>
     */
    private static final class PepperingPasswordEncoder implements PasswordEncoder {

        /**
         * Базовый BCrypt-encoder, который выполняет фактическое хеширование и сравнение.
         */
        private final PasswordEncoder delegate;

        /**
         * Текущий pepper для всех новых хэшей.
         */
        private final String activePepper;

        /**
         * Полный список pepper для чтения уже существующих хэшей.
         *
         * <p>Первым всегда идёт активный pepper, затем legacy-варианты.</p>
         */
        private final List<String> acceptedPeppers;

        /**
         * Создаёт encoder с поддержкой активного и legacy pepper.
         *
         * @param delegate базовый encoder
         * @param activePepper текущий pepper для новых записей
         * @param legacyPeppers старые pepper для мягкой ротации
         */
        private PepperingPasswordEncoder(
                PasswordEncoder delegate,
                String activePepper,
                List<String> legacyPeppers
        ) {
            this.delegate = delegate;
            this.activePepper = activePepper;
            this.acceptedPeppers = buildAcceptedPeppers(activePepper, legacyPeppers);
        }

        @Override
        public String encode(CharSequence rawPassword) {

            // Для новых хэшей всегда используем только активный pepper.
            return delegate.encode(applyPepper(rawPassword, activePepper));
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {

            // Сначала пытаемся проверить hash через текущий и legacy pepper.
            for (String candidatePepper : acceptedPeppers) {
                if (delegate.matches(applyPepper(rawPassword, candidatePepper), encodedPassword)) {
                    return true;
                }
            }

            // В самом конце оставляем fallback на исторические хэши без pepper,
            // чтобы rollout не ломал логин и проверку trusted client secret.
            return delegate.matches(normalizeRawPassword(rawPassword), encodedPassword);
        }

        @Override
        public boolean upgradeEncoding(String encodedPassword) {
            return delegate.upgradeEncoding(encodedPassword);
        }

        /**
         * Собирает итоговый порядок проверки pepper без дублей.
         *
         * @param activePepper текущий активный pepper
         * @param legacyPeppers legacy pepper для ротации
         * @return список pepper в порядке проверки
         */
        private static List<String> buildAcceptedPeppers(String activePepper, List<String> legacyPeppers) {
            List<String> peppersInCheckOrder = new ArrayList<>();
            peppersInCheckOrder.add(activePepper);

            for (String legacyPepper : legacyPeppers) {
                if (!activePepper.equals(legacyPepper)) {
                    peppersInCheckOrder.add(legacyPepper);
                }
            }
            return List.copyOf(peppersInCheckOrder);
        }

        /**
         * Применяет pepper к входной строке перед BCrypt.
         *
         * @param rawPassword исходное значение
         * @param pepper pepper для текущей попытки
         * @return строка, которая реально идёт в delegate encoder
         */
        private static String applyPepper(CharSequence rawPassword, String pepper) {
            return pepper + normalizeRawPassword(rawPassword);
        }

        /**
         * Приводит вход к null-safe строке.
         *
         * @param rawPassword исходное значение
         * @return безопасная строка для encoder-а
         */
        private static String normalizeRawPassword(CharSequence rawPassword) {
            return rawPassword == null ? "" : rawPassword.toString();
        }
    }
}
