package com.flexikanban.emailservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Главный класс запуска Spring Boot-приложения email-сервиса.
 * <p>
 * Отвечает за инициализацию контекста Spring и запуск встроенного сервера.
 */
@SpringBootApplication
public class EmailServiceApplication {

	/**
	 * Точка входа в приложение.
	 *
	 * @param args аргументы командной строки (не используются напрямую)
	 */
	public static void main(String[] args) {
		SpringApplication.run(EmailServiceApplication.class, args);
	}
}
