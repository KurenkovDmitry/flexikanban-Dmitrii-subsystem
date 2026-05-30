package com.flexikanban.userservice.email;

import org.springframework.web.util.HtmlUtils;

import java.net.URI;

/**
 * Утилитный класс с HTML-шаблонами email-писем.
 *
 * <p>Назначение:</p>
 * <ul>
 *   <li>централизованно хранить готовые HTML-шаблоны писем;</li>
 *   <li>экранировать динамические значения до вставки в HTML;</li>
 *   <li>не допускать попадания в письмо небезопасных confirmation-ссылок.</li>
 * </ul>
 */
public final class EmailTemplates {

    /**
     * Имя по умолчанию, если персонализированное имя пользователя отсутствует.
     */
    private static final String DEFAULT_GREETING_NAME = "пользователь";

    /**
     * Базовый CSS-стиль, общий для всех email-шаблонов.
     *
     * <p>Назначение:</p>
     * <ul>
     *   <li>обеспечить единый визуальный стиль писем;</li>
     *   <li>подсветить основной CTA-блок;</li>
     *   <li>сделать письмо читаемым даже в упрощенных email-клиентах.</li>
     * </ul>
     */
    private static final String BASE_STYLE = """
        <style>
            body {
                font-family: Arial, sans-serif;
                background: linear-gradient(135deg, #f0e5ff 0%, #e6d5f9 30%, #ffffff 100%);
                color: #1a0030;
                padding: 20px;
            }
            .card {
                background-color: #ffffff;
                border-radius: 12px;
                padding: 20px;
                max-width: 600px;
                margin: auto;
                box-shadow: 0 8px 24px -6px rgba(0, 0, 0, 0.08);
                border: 1px solid rgba(145, 105, 193, 0.15);
            }
            h1 {
                color: #87479d;
                font-size: 1.5rem;
            }
            a.button {
                display: inline-block;
                padding: 12px 20px;
                background: linear-gradient(45deg, #87479d, #ce85e1);
                color: white;
                border-radius: 8px;
                text-decoration: none;
                font-weight: bold;
                margin-top: 20px;
            }
            .footer {
                margin-top: 20px;
                font-size: 0.85rem;
                color: #6a3a7d;
            }
        </style>
    """;

    /**
     * Закрытый конструктор не дает создавать экземпляры утилитного класса.
     */
    private EmailTemplates() {
    }

    /**
     * Формирует HTML-письмо для подтверждения регистрации пользователя.
     *
     * <p>Перед сборкой HTML метод дополнительно:</p>
     * <ul>
     *   <li>экранирует имя пользователя;</li>
     *   <li>проверяет, что ссылка абсолютная и использует только http/https;</li>
     *   <li>раздельно экранирует ссылку для текста и для HTML-атрибута {@code href}.</li>
     * </ul>
     *
     * @param username имя пользователя для приветствия
     * @param link ссылка подтверждения регистрации
     * @return готовая HTML-строка письма
     */
    public static String registrationConfirmation(String username, String link) {

        // Нормализуем и экранируем пользовательское имя,
        // чтобы потенциальный HTML из имени не попал в письмо как разметка.
        String safeUsername = escapeHtmlText(resolveDisplayName(username));

        // Проверяем ссылку отдельно до экранирования,
        // чтобы не превращать ошибку конфигурации в небезопасный href.
        String validatedLink = validateConfirmationLink(link);
        String safeHref = escapeHtmlAttribute(validatedLink);
        String safeLinkText = escapeHtmlText(validatedLink);

        // Собираем HTML письма только из уже безопасных значений.
        return BASE_STYLE + """
            <div class="card">
                <h1>Здравствуйте, %1$s!</h1>
                <p>Спасибо за регистрацию в нашей системе. Для завершения регистрации, пожалуйста, подтвердите свой email.</p>
                <a href="%2$s" class="button">Подтвердить аккаунт</a>
                <p style="margin-top:16px;word-break:break-all;">
                    Если кнопка не работает, откройте полную ссылку вручную:<br>
                    <a href="%2$s">%3$s</a>
                </p>
                <div class="footer">
                    Если вы не регистрировались у нас, просто проигнорируйте это письмо.
                </div>
            </div>
        """.formatted(safeUsername, safeHref, safeLinkText);
    }

    /**
     * Формирует HTML-письмо для сценария сброса пароля.
     *
     * <p>Перед сборкой HTML метод экранирует все динамические значения,
     * чтобы временный пароль и имя пользователя не могли сломать разметку письма.</p>
     *
     * @param username имя пользователя
     * @param newPassword временный пароль, отправляемый пользователю
     * @return готовая HTML-строка письма
     */
    public static String passwordReset(String username, String newPassword) {

        // Для приветствия используем безопасное отображаемое имя,
        // а сам временный пароль экранируем перед вставкой в HTML.
        String safeUsername = escapeHtmlText(resolveDisplayName(username));
        String safePassword = escapeHtmlText(requireText(newPassword, "Временный пароль обязателен"));

        return BASE_STYLE + """
            <div class="card">
                <h1>Сброс пароля</h1>
                <p>Здравствуйте, %s! Мы сгенерировали для вас временный пароль:</p>
                <p style="font-size:1.2rem; font-weight:bold; color:#3f006f;">%s</p>
                <p>Пожалуйста, смените его после входа в систему.</p>
                <div class="footer">
                    Если вы не запрашивали сброс пароля, свяжитесь с поддержкой.
                </div>
            </div>
        """.formatted(safeUsername, safePassword);
    }

    /**
     * Формирует HTML-письмо о новом входе в аккаунт.
     *
     * @param username имя пользователя
     * @param clientLabel человекочитаемая подпись клиента
     * @param occurredAtLabel время входа в человекочитаемом виде
     * @return готовая HTML-строка письма
     */
    public static String successfulLoginVerification(String username, String clientLabel, String occurredAtLabel) {
        String safeUsername = escapeHtmlText(resolveDisplayName(username));
        String safeClientLabel = escapeHtmlText(requireText(clientLabel, "Подпись клиента обязательна"));
        String safeOccurredAtLabel = escapeHtmlText(requireText(occurredAtLabel, "Время входа обязательно"));

        return BASE_STYLE + """
            <div class="card">
                <h1>Новый вход в аккаунт</h1>
                <p>Здравствуйте, %s.</p>
                <p>Мы зафиксировали новый вход в ваш аккаунт.</p>
                <p><strong>Устройство:</strong> %s</p>
                <p><strong>Время:</strong> %s</p>
                <p><strong>Это точно были вы?</strong></p>
                <p>Если да, ничего делать не нужно.</p>
                <p>Если вы не узнаёте этот вход, срочно смените пароль и проверьте активные сессии.</p>
                <div class="footer">
                    Это техническое уведомление системы безопасности.
                </div>
            </div>
        """.formatted(safeUsername, safeClientLabel, safeOccurredAtLabel);
    }

    /**
     * Возвращает имя для приветствия без пустых значений.
     *
     * @param username исходное имя пользователя
     * @return исходное имя без внешних пробелов или безопасный fallback
     */
    private static String resolveDisplayName(String username) {
        if (username == null || username.isBlank()) {
            return DEFAULT_GREETING_NAME;
        }
        return username.trim();
    }

    /**
     * Проверяет, что confirmation-ссылка абсолютная и использует только http/https.
     *
     * @param link исходная ссылка подтверждения
     * @return нормализованная ссылка без внешних пробелов
     */
    private static String validateConfirmationLink(String link) {
        String normalizedLink = requireText(link, "Ссылка подтверждения обязательна").trim();
        URI uri;
        try {
            uri = URI.create(normalizedLink);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Ссылка подтверждения имеет некорректный формат", ex);
        }

        // Нам нужен именно публичный абсолютный URL,
        // а не относительный путь или кастомная схема вроде javascript:.
        if (!uri.isAbsolute()) {
            throw new IllegalArgumentException("Ссылка подтверждения должна быть абсолютной");
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("Ссылка подтверждения должна использовать http или https");
        }

        // user-info в ссылке подтверждения не нужен и только усложняет безопасную эксплуатацию.
        if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
            throw new IllegalArgumentException("Ссылка подтверждения не должна содержать user-info");
        }

        return normalizedLink;
    }

    /**
     * Экранирует значение для вставки в видимый HTML-текст.
     *
     * @param rawValue исходное значение
     * @return HTML-safe строка
     */
    private static String escapeHtmlText(String rawValue) {
        return HtmlUtils.htmlEscape(rawValue);
    }

    /**
     * Экранирует значение для вставки в HTML-атрибут.
     *
     * @param rawValue исходное значение атрибута
     * @return HTML-safe строка
     */
    private static String escapeHtmlAttribute(String rawValue) {
        return HtmlUtils.htmlEscape(rawValue);
    }

    /**
     * Проверяет, что обязательная строка не пустая.
     *
     * @param value исходное значение
     * @param errorMessage сообщение ошибки
     * @return исходная строка, если она непустая
     */
    private static String requireText(String value, String errorMessage) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return value;
    }
}
