package com.flexikanban.emailservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Тесты OpenAPI-конфигурации email-сервиса.
 */
class OpenApiConfigTest {

    /**
     * Проверяет metadata swagger-спецификации.
     */
    @Test
    void customOpenAPIReturnsExpectedMetadata() {
        OpenApiConfig config = new OpenApiConfig();

        OpenAPI openAPI = config.customOpenAPI();

        assertNotNull(openAPI, "expected.openAPI!=null actual.openAPI=null");
        assertNotNull(openAPI.getInfo(), "expected.openAPI.info!=null actual.openAPI.info=null");
        assertEquals(
                "Email Service API",
                openAPI.getInfo().getTitle(),
                "expected.info.title='Email Service API' actual.info.title='%s'".formatted(openAPI.getInfo().getTitle())
        );
        assertEquals(
                "1.0",
                openAPI.getInfo().getVersion(),
                "expected.info.version='1.0' actual.info.version='%s'".formatted(openAPI.getInfo().getVersion())
        );
        assertEquals(
                "API для отправки писем",
                openAPI.getInfo().getDescription(),
                "expected.info.description='API для отправки писем' actual.info.description='%s'".formatted(openAPI.getInfo().getDescription())
        );
    }
}
