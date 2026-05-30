package com.flexikanban.emailservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Smoke-тест загрузки Spring Boot контекста email-сервиса.
 */
@SpringBootTest(properties = {
		"EMAIL_USERNAME=test@flexikanban.local",
		"EMAIL_PASSWORD=test-password",
		"GRPC_PORT=-1",
		"KAFKA_BOOTSTRAP_SERVERS=localhost:9092",
		"cors.allowed-origins=http://localhost:3000",
		"spring.autoconfigure.exclude=net.devh.boot.grpc.server.autoconfigure.GrpcServerMetricAutoConfiguration"
})
@ActiveProfiles("test")
class EmailServiceApplicationTests {

	/**
	 * Проверяет, что минимальный test-context поднимается без ошибок биндинга и конфигурации.
	 */
	@Test
	void contextLoads() {
		// Тест только проверяет загрузку контекста
	}
}
