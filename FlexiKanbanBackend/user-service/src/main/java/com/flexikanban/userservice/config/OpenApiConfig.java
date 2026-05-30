package com.flexikanban.userservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурация OpenAPI/Swagger для user-service.
 *
 * <p>Важный момент этой версии конфигурации:
 * версия API больше не захардкожена в Java-коде,
 * а берётся из build metadata, если она доступна.</p>
 */
@Configuration
public class OpenApiConfig {

    /**
     * Создаёт объект OpenAPI с метаданными сервиса.
     *
     * @param buildPropertiesProvider провайдер build-info Spring Boot
     * @return сконфигурированная спецификация OpenAPI
     */
    @Bean
    public OpenAPI customOpenAPI(ObjectProvider<BuildProperties> buildPropertiesProvider) {
        return new OpenAPI()
                .info(new Info()
                        .title("User Service API")
                        .version(resolveVersion(buildPropertiesProvider.getIfAvailable()))
                        .description("API для работы с пользователем"));
    }

    /**
     * Определяет версию API.
     *
     * <p>Порядок источников такой:
     * <ol>
     *   <li>build-info Spring Boot, если сборка его сгенерировала;</li>
     *   <li>Implementation-Version из манифеста, если сервис запущен из jar;</li>
     *   <li>локальный fallback `local`, если сервис стартует из IDE без build metadata.</li>
     * </ol>
     * </p>
     */
    private String resolveVersion(BuildProperties buildProperties) {
        if (buildProperties != null && buildProperties.getVersion() != null && !buildProperties.getVersion().isBlank()) {
            return buildProperties.getVersion();
        }

        String implementationVersion = OpenApiConfig.class.getPackage().getImplementationVersion();
        if (implementationVersion != null && !implementationVersion.isBlank()) {
            return implementationVersion;
        }

        return "local";
    }
}
