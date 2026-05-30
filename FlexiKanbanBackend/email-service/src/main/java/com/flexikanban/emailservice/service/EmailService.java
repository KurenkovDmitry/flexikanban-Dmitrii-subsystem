package com.flexikanban.emailservice.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

/**
 * Сервис для отправки email-сообщений с метриками и логированием.
 *
 * Использует JavaMailSender для отправки,
 * Micrometer для сбора метрик (счётчик и таймер),
 * SLF4J для логов.
 */
@Service
@RequiredArgsConstructor
public class EmailService {

    /**
     * Spring Mail sender для прямой SMTP-отправки.
     */
    private final JavaMailSender mailSender;
    /**
     * Счётчик успешно отправленных писем.
     */
    private final Counter emailCounter;
    /**
     * Таймер длительности SMTP-операций.
     */
    private final Timer emailTimer;
    /**
     * Логгер сервиса отправки писем.
     */
    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);

    /**
     * Технический email-адрес отправителя, который подставляется в SMTP-сообщение.
     */
    @Value("${spring.mail.username}")
    private String fromEmail;

    /**
     * Отправляет email-сообщение и фиксирует метрики времени и количества.
     *
     * @param to      адрес получателя
     * @param subject тема письма
     * @param body    текст письма
     */
    public void sendEmail(String to, String subject, String body) {
        Timer.Sample sample = Timer.start();

        try {
            // Формируем минимальное текстовое письмо без HTML и вложений.
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);

            // Успешную отправку учитываем только после фактического вызова mailSender.
            emailCounter.increment();
            logger.info("Email sent to {}", to);
        } catch (Exception e) {
            logger.error("Failed to send email to {}: {}", to, e.getMessage());
            throw e;
        } finally {
            // Таймер останавливаем и для success, и для failure, чтобы метрика отражала реальную задержку.
            sample.stop(emailTimer);
        }
    }
}
