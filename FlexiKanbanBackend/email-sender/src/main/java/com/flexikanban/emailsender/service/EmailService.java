package com.flexikanban.emailsender.service;

import org.springframework.beans.factory.annotation.Value;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * Сервис отправки электронных писем через заранее настроенные SMTP-аккаунты.
 *
 * <p>В отличие от round-robin модели, здесь выбор отправителя жёстко привязан
 * к Kafka-источнику сообщения. Это делает поведение предсказуемым:
 * priority-topic и proto-topic всегда используют закреплённые аккаунты,
 * а при ошибке возможен одношаговый fallback на другой доступный sender.</p>
 */
@Service
public class EmailService {

    /**
     * Полный неизменяемый список настроенных SMTP-аккаунтов.
     */
    private final List<ConfiguredMailSender> mailSenders;

    /**
     * Основной sender для priority-потока.
     */
    private final ConfiguredMailSender prioritySender;

    /**
     * Основной sender для protobuf/internal-потока.
     */
    private final ConfiguredMailSender protoSender;

    /**
     * Имя Kafka-топика, считающегося priority-источником.
     */
    private final String priorityTopic;

    /**
     * Имя Kafka-топика для protobuf/internal-сообщений.
     */
    private final String protoTopic;

    /**
     * Логгер операций отправки и fallback-сценариев.
     */
    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);

    /**
     * Собирает SMTP-роутинг сервиса из конфигурации.
     *
     * <p>Поле {@code spring.mail.accounts} ожидается в формате
     * {@code user1:pass1;user2:pass2;...}. Каждая валидная пара превращается
     * в отдельный {@link JavaMailSender}, после чего для priority/proto-ролей
     * выбираются sender'ы по индексам.</p>
     *
     * @param accountsConfig строка со списком SMTP-аккаунтов
     * @param priorityIndex индекс sender'а для priority topic
     * @param protoIndex индекс sender'а для protobuf topic
     * @param priorityTopic имя priority topic
     * @param protoTopic имя protobuf topic
     * @throws IllegalStateException если не удалось собрать ни одного валидного SMTP-аккаунта
     */
    public EmailService(@Value("${spring.mail.accounts}") String accountsConfig,
                        @Value("${spring.mail.routing.priority-index:0}") int priorityIndex,
                        @Value("${spring.mail.routing.proto-index:1}") int protoIndex,
                        @Value("${app.kafka.topics.priority.name:email-priority}") String priorityTopic,
                        @Value("${app.kafka.topics.proto.name:email-proto}") String protoTopic) {
        List<ConfiguredMailSender> senders = new ArrayList<>();
        String[] accounts = accountsConfig.split(";");

        for (String account : accounts) {
            // Разбиваем запись ровно на логин и пароль, не теряя двоеточия внутри пароля.
            String[] parts = account.split(":", 2);
            if (parts.length == 2) {
                String username = parts[0].trim();
                String password = parts[1].trim();
                if (!username.isEmpty() && !password.isEmpty()) {
                    // Для каждой валидной учётки поднимаем отдельный JavaMailSender.
                    JavaMailSender sender = createMailSender(username, password);
                    senders.add(new ConfiguredMailSender(sender, username));
                    logger.info("Configured mail sender for: {}", username);
                }
            }
        }

        if (senders.isEmpty()) {
            logger.error("No mail senders configured! Please check 'spring.mail.accounts' property.");
            throw new IllegalStateException("No mail senders configured");
        }

        // После валидации конфигурации фиксируем набор sender'ов как неизменяемый.
        this.mailSenders = Collections.unmodifiableList(senders);
        this.prioritySender = selectSenderByIndex(priorityIndex, this.mailSenders, "priority");
        this.protoSender = selectSenderByIndex(protoIndex, this.mailSenders, "proto");
        this.priorityTopic = priorityTopic;
        this.protoTopic = protoTopic;
    }

    /**
     * Создаёт SMTP-клиент для конкретной учётной записи.
     *
     * @param username имя пользователя (email)
     * @param password пароль
     * @return настроенный {@link JavaMailSender}
     */
    private JavaMailSender createMailSender(String username, String password) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("smtp.gmail.com");
        sender.setPort(587);
        sender.setUsername(username);
        sender.setPassword(password);

        // Настраиваем обязательные SMTP-параметры Gmail и таймауты сети.
        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.writetimeout", "5000");

        return sender;
    }

    /**
     * Отправляет письмо, выбирая основной SMTP-аккаунт по Kafka-topic источника.
     *
     * <p>Если основной sender падает, сервис один раз пробует fallback sender.
     * Исключение пробрасывается наружу только если fallback отсутствует
     * или тоже не смог доставить письмо.</p>
     *
     * @param to адрес получателя
     * @param subject тема письма
     * @param body содержимое письма
     * @param sourceTopic Kafka-topic, из которого пришло задание
     * @throws Exception ошибка, если отправка не удалась ни основным, ни fallback sender'ом
     */
    public void sendEmail(String to, String subject, String body, String sourceTopic) throws Exception {
        if (mailSenders.isEmpty()) {
            throw new IllegalStateException("No mail senders configured");
        }

        // Определяем основной sender из source topic и сразу готовим запасной маршрут.
        ConfiguredMailSender primarySender = selectSenderByTopic(sourceTopic);
        ConfiguredMailSender fallbackSender = selectFallbackSender(primarySender);

        try {
            sendViaSender(primarySender, to, subject, body);
        } catch (Exception primaryEx) {
            if (fallbackSender != null) {
                logger.warn("Primary sender failed for topic {}. Trying fallback sender.", sourceTopic, primaryEx);
                sendViaSender(fallbackSender, to, subject, body);
                return;
            }
            throw primaryEx;
        }
    }

    /**
     * Отправляет письмо по дефолтному protobuf/internal-маршруту.
     *
     * @param to адрес получателя
     * @param subject тема письма
     * @param body содержимое письма
     * @throws Exception ошибка SMTP-отправки
     */
    public void sendEmail(String to, String subject, String body) throws Exception {
        sendEmail(to, subject, body, protoTopic);
    }

    /**
     * Выполняет фактическую отправку письма через конкретный SMTP-аккаунт.
     *
     * @param configuredSender sender с привязанным email-адресом
     * @param to адрес получателя
     * @param subject тема письма
     * @param body HTML- или text-body письма
     * @throws Exception любая ошибка формирования или отправки MIME-сообщения
     */
    private void sendViaSender(ConfiguredMailSender configuredSender,
                               String to,
                               String subject,
                               String body) throws Exception {
        // Формируем MIME-сообщение вручную, чтобы контролировать отправителя и HTML-body.
        MimeMessage message = configuredSender.sender().createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(configuredSender.email());
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(body, true);

        // После полной сборки отдаём письмо в JavaMailSender.
        configuredSender.sender().send(message);

        logger.info("HTML Email sent to {} using {}", to, configuredSender.email());
    }

    /**
     * Возвращает основной sender для указанного Kafka-topic.
     *
     * @param sourceTopic имя topic-источника
     * @return sender, закреплённый за маршрутом
     */
    private ConfiguredMailSender selectSenderByTopic(String sourceTopic) {
        if (priorityTopic.equals(sourceTopic)) {
            return prioritySender;
        }
        if (protoTopic.equals(sourceTopic)) {
            return protoSender;
        }
        // Неизвестный topic не блокирует отправку: используем стандартный proto-route.
        logger.warn("Unknown source topic {}. Using proto sender by default.", sourceTopic);
        return protoSender;
    }

    /**
     * Выбирает fallback sender, отличный от основного.
     *
     * @param primarySender основной sender для текущей попытки
     * @return альтернативный sender или {@code null}, если запасного маршрута нет
     */
    private ConfiguredMailSender selectFallbackSender(ConfiguredMailSender primarySender) {
        if (mailSenders.size() < 2) {
            return null;
        }
        for (ConfiguredMailSender sender : mailSenders) {
            if (sender != primarySender) {
                return sender;
            }
        }
        return null;
    }

    /**
     * Возвращает sender по конфигурационному индексу.
     *
     * <p>Если индекс некорректен, сервис не падает,
     * а использует sender с индексом {@code 0} как безопасный fallback.</p>
     *
     * @param index индекс sender'а в списке
     * @param senders список доступных sender'ов
     * @param role логическое имя маршрута для логирования
     * @return sender для заданной роли
     */
    private ConfiguredMailSender selectSenderByIndex(int index, List<ConfiguredMailSender> senders, String role) {
        if (index >= 0 && index < senders.size()) {
            return senders.get(index);
        }
        logger.warn("Invalid {} sender index {}. Fallback to index 0.", role, index);
        return senders.getFirst();
    }

    /**
     * Локальный immutable carrier для SMTP-клиента и его email-адреса.
     *
     * @param sender настроенный SMTP-клиент
     * @param email email-адрес отправителя
     */
    private record ConfiguredMailSender(JavaMailSender sender, String email) {
    }
}
