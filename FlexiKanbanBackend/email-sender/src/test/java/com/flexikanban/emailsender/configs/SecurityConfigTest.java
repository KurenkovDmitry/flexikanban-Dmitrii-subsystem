package com.flexikanban.emailsender.configs;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebMvc-тесты security-конфигурации email-sender.
 *
 * <p>Набор сценариев здесь минимальный, но достаточный:
 * actuator должен быть публичным, остальные endpoint'ы — требовать JWT,
 * а аутентифицированный запрос должен проходить security-слой и упираться уже в отсутствие handler'а.</p>
 */
@WebMvcTest
@Import(SecurityConfig.class)
class SecurityConfigTest {

    /**
     * MockMvc-клиент для проверки HTTP security chain.
     */
    @Autowired
    private MockMvc mockMvc;

    /**
     * Проверяет, что actuator endpoint не требует JWT.
     */
    @Test
    void actuatorEndpointIsAccessibleWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(result -> assertNotEquals(
                        401,
                        result.getResponse().getStatus(),
                        "input.path=/actuator/health expected.status!=401 actual.status=%d".formatted(result.getResponse().getStatus())
                ));
    }

    /**
     * Проверяет, что обычный GET endpoint без JWT блокируется.
     */
    @Test
    void getEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/test/ping"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Проверяет, что обычный POST endpoint без JWT тоже блокируется.
     */
    @Test
    void postEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(
                        post("/test/echo")
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello")
                )
                .andExpect(status().isUnauthorized());
    }

    /**
     * Проверяет, что валидно аутентифицированный запрос проходит security и доходит до 404.
     */
    @Test
    void authenticatedRequestPassesSecurityAndFallsThroughToNotFound() throws Exception {
        mockMvc.perform(
                        // Передаём JWT с корректным audience, чтобы пройти audienceValidator.
                        get("/test/ping")
                                .with(jwt().jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                )
                .andExpect(status().isNotFound());
    }
}
