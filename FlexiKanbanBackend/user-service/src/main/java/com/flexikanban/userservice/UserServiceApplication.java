package com.flexikanban.userservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.flexikanban.userservice.config.AuthThrottleProperties;

/**
 * Главный класс запуска Spring Boot приложения user-service.
 *
 * <p>Этот класс является точкой входа в приложение и отвечает за:</p>
 * <ul>
 *   <li>инициализацию Spring-контекста;</li>
 *   <li>автоматическое сканирование компонентов (Component Scan);</li>
 *   <li>включение автоконфигурации Spring Boot;</li>
 *   <li>включение дополнительных механизмов, таких как scheduling и configuration properties.</li>
 * </ul>
 *
 * <p>Аннотации:</p>
 * <ul>
 *   <li>{@link SpringBootApplication} — агрегирует:
 *     <ul>
 *       <li>{@code @Configuration}</li>
 *       <li>{@code @EnableAutoConfiguration}</li>
 *       <li>{@code @ComponentScan}</li>
 *     </ul>
 *     и включает базовую инфраструктуру Spring Boot; здесь дополнительно
 *     отключено proxying configuration-методов, потому что сам класс
 *     не объявляет локальные {@code @Bean} методы;</li>
 *
 *   <li>{@link EnableScheduling} — включает поддержку планировщика задач
 *   (аннотации {@code @Scheduled}), что позволяет выполнять фоновые задачи
 *   по расписанию;</li>
 *
 *   <li>{@link EnableConfigurationProperties} — регистрирует класс
 *   {@link AuthThrottleProperties} как бин, позволяя автоматически
 *   связывать значения из {@code application.yml / application.properties}
 *   с Java-объектом.</li>
 * </ul>
 *
 * <p>Важно:</p>
 * <ul>
 *   <li>расположение этого класса определяет базовый пакет для сканирования
 *       (все подпакеты будут автоматически подхвачены Spring);</li>
 *   <li>именно отсюда начинается жизненный цикл приложения;</li>
 *   <li>все конфигурации, сервисы, контроллеры и компоненты должны находиться
 *       в этом пакете или ниже, чтобы быть автоматически зарегистрированными.</li>
 * </ul>
 */
@SpringBootApplication(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(AuthThrottleProperties.class)
public class UserServiceApplication {

	/**
	 * Точка входа в приложение.
	 *
	 * <p>Метод запускает Spring Boot приложение, поднимает контекст,
	 * инициализирует все бины и начинает обработку входящих запросов.</p>
	 *
	 * <p>Под капотом:</p>
	 * <ul>
	 *   <li>создается {@link org.springframework.context.ApplicationContext};</li>
	 *   <li>инициализируются все компоненты;</li>
	 *   <li>запускается встроенный веб-сервер (Tomcat/Jetty/Undertow);</li>
	 *   <li>приложение становится готовым принимать HTTP-запросы.</li>
	 * </ul>
	 *
	 * @param args аргументы командной строки (могут использоваться для
	 *             передачи параметров конфигурации при запуске)
	 */
	public static void main(String[] args) {

		// Запуск Spring Boot приложения.
		SpringApplication.run(UserServiceApplication.class, args);
	}
}
