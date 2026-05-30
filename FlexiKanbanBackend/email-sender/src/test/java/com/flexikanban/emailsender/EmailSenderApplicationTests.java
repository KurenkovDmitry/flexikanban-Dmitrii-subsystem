package com.flexikanban.emailsender;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Smoke-тест Spring Boot контекста email-sender.
 *
 * <p>Тест проверяет, что базовый application context поднимается
 * на минимальном наборе тестовых свойств без реального Kafka и gRPC runtime.</p>
 */
@SpringBootTest(properties = {
		"EMAIL_ACCOUNTS=test1@example.com:pass1;test2@example.com:pass2",
		"KAFKA_BOOTSTRAP_SERVERS=localhost:9092",
		"KAFKA_EMAIL_CONSUMER_GROUP_ID=test-group",
		"spring.kafka.listener.auto-startup=false",
		"grpc.server.port=-1",
		"spring.autoconfigure.exclude=net.devh.boot.grpc.server.autoconfigure.GrpcServerMetricAutoConfiguration"
})
class EmailSenderApplicationTests {

	/**
	 * Проверяет, что Spring Boot-контекст собирается без исключений.
	 */
	@Test
	void contextLoads() {
	}

}
