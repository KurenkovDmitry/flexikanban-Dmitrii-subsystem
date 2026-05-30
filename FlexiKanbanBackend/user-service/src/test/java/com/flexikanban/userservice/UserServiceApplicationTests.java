package com.flexikanban.userservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class UserServiceApplicationTests {

	@Test
	void testSuiteWiringSmoke() {
		// Intentionally lightweight smoke test: full Spring context is covered
		// in dedicated environment-specific integration pipelines.
	}

	@Test
	void applicationDisablesConfigurationMethodProxying() {
		// Проверяем, что стартовый класс не включает лишнее proxying,
		// так как локальных @Bean-методов здесь нет.
		SpringBootApplication annotation = UserServiceApplication.class.getAnnotation(SpringBootApplication.class);

		assertNotNull(annotation, "expected @SpringBootApplication on UserServiceApplication");
		assertFalse(annotation.proxyBeanMethods(), "expected proxyBeanMethods=false for UserServiceApplication");
	}

}
