package com.flexikanban.emailsender;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Точка входа Spring Boot для сервиса доставки писем.
 *
 * <p>Класс намеренно оставлен минимальным:
 * он только поднимает Spring-контекст и передаёт управление
 * конфигурации, Kafka-listener'ам и сервисному слою.</p>
 */
@SpringBootApplication
public class EmailSenderApplication {

	/**
	 * Запускает приложение и инициализирует все Spring-бины модуля.
	 *
	 * @param args аргументы командной строки
	 */
	public static void main(String[] args) {
		SpringApplication.run(EmailSenderApplication.class, args);
	}
}
