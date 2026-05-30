package com.flexikanban.emailservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурация OpenAPI (Swagger) для документации REST API email-сервиса.
 * <p>
 * Используется библиотека springdoc-openapi для генерации спецификации OpenAPI 3.
 */
@Configuration
public class OpenApiConfig {

    /**
     * Создаёт и настраивает описание OpenAPI для email-сервиса.
     *
     * @return объект {@link OpenAPI}, содержащий метаинформацию об API
     */
    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                // Держим swagger metadata минимальным и стабильным, без runtime-зависимостей.
                .info(new Info()
                        .title("Email Service API")
                        .version("1.0")
                        .description("API для отправки писем"));
    }
}
