package com.flexikanban.emailservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;

/**
 * Конфигурация CORS (Cross-Origin Resource Sharing) для email-сервиса.
 * <p>
 * Позволяет клиентским приложениям, размещённым на других доменах, выполнять кросс-доменные HTTP-запросы
 * к backend-сервису.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    /**
     * Список origin, которым разрешён доступ к REST API email-сервиса.
     */
    @Value("${cors.allowed-origins}")
    private String[] allowedOrigins;

    /**
     * Настраивает глобальные CORS-мэппинги для всего приложения.
     *
     * @param registry объект, с помощью которого добавляются правила CORS
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                // CORS применяем ко всему REST слою сервиса.
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                // Разрешаем кэшировать preflight-ответ, чтобы не создавать лишний шум.
                .maxAge(3600);
    }
}
