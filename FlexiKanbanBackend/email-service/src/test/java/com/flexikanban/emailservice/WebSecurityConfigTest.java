package com.flexikanban.emailservice;

import com.flexikanban.emailservice.controller.EmailController;
import com.flexikanban.emailservice.kafka.EmailKafkaProducer;
import com.flexikanban.emailservice.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.core.convert.converter.Converter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Тесты конфигурации безопасности REST API email-сервиса.
 */
@WebMvcTest(controllers = EmailController.class)
@Import(WebSecurityConfig.class)
class WebSecurityConfigTest {

    /**
     * MVC-клиент для проверки security rules без поднятия полного HTTP-сервера.
     */
    @Autowired
    private MockMvc mockMvc;

    /**
     * Заглушка SMTP-сервиса, которая не должна вызываться при blocked запросах.
     */
    @MockBean
    private EmailService emailService;

    /**
     * Заглушка Kafka-продюсера для проверки доступа к priority endpoint.
     */
    @MockBean
    private EmailKafkaProducer emailKafkaProducer;

    /**
     * Проверяет, что тестовый REST endpoint недоступен без bearer token.
     */
    @Test
    void emailApiEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(
                        post("/api/email/send")
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(new byte[]{1, 2, 3})
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(emailService);
    }

    /**
     * Проверяет, что обычный пользователь не может вызывать REST endpoint email-отправки.
     */
    @Test
    void emailApiEndpointRejectsNonAdminJwt() throws Exception {
        mockMvc.perform(
                        post("/api/email/send")
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
                                        .jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(new byte[]{1, 2, 3})
                )
                .andExpect(status().isForbidden());

        verifyNoInteractions(emailService);
    }

    /**
     * Проверяет, что admin JWT проходит security-слой и доходит до контроллера.
     */
    @Test
    void emailApiEndpointAllowsAdminJwt() throws Exception {
        mockMvc.perform(
                        post("/api/email/send")
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                        .jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .content(new byte[]{1, 2, 3})
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(emailService);
    }

    /**
     * Проверяет обязательность авторизации для priority REST endpoint.
     */
    @Test
    void priorityEmailEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(
                        post("/api/email/priority/send")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"to\":\"user@example.com\",\"subject\":\"Hi\",\"body\":\"Body\"}")
                )
                .andExpect(status().isUnauthorized());
    }

    /**
     * Проверяет запрет priority endpoint для неадминистративного JWT.
     */
    @Test
    void priorityEmailEndpointRejectsNonAdminJwt() throws Exception {
        mockMvc.perform(
                        post("/api/email/priority/send")
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
                                        .jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"to\":\"user@example.com\",\"subject\":\"Hi\",\"body\":\"Body\"}")
                )
                .andExpect(status().isForbidden());

        verifyNoInteractions(emailKafkaProducer);
    }

    /**
     * Проверяет, что администратор может использовать priority REST endpoint.
     */
    @Test
    void priorityEmailEndpointAllowsAdminJwt() throws Exception {
        mockMvc.perform(
                        post("/api/email/priority/send")
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                        .jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"to\":\"user@example.com\",\"subject\":\"Hi\",\"body\":\"Body\"}")
                )
                .andExpect(status().isOk());
    }

    /**
     * Проверяет, что не-whitelisted маршруты требуют JWT.
     */
    @Test
    void nonWhitelistedEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/secured/ping"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Проверяет, что после успешной авторизации запрос доходит до MVC и получает обычный 404.
     */
    @Test
    void nonWhitelistedEndpointPassesSecurityAndReturnsNotFound() throws Exception {
        mockMvc.perform(
                        get("/secured/ping")
                                .with(jwt().jwt(token -> token.claim("aud", java.util.List.of("flexikanban-services"))))
                )
                .andExpect(status().isNotFound());
    }

    /**
     * Проверяет, что swagger UI не режется security-конфигурацией.
     */
    @Test
    void swaggerPathIsNotBlockedBySecurityRule() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(result -> assertNotEquals(
                        401,
                        result.getResponse().getStatus(),
                        "input.path=/swagger-ui/index.html expected.status!=401 actual.status=%d".formatted(result.getResponse().getStatus())
                ));
    }

    /**
     * Проверяет маппинг custom claim {@code roles} в authority Spring Security.
     */
    @Test
    void jwtAuthenticationConverterMapsRolesClaimToRoleAuthorities() {
        WebSecurityConfig config = new WebSecurityConfig();
        Converter<Jwt, ? extends AbstractAuthenticationToken> converter = config.jwtAuthenticationConverter();

        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .claim("sub", "admin@example.com")
                .claim("roles", java.util.List.of(
                        "admin",
                        " ROLE_OWNER ",
                        java.util.Map.of("authority", "ROLE_ADMIN"),
                        ""
                ))
                .build();

        AbstractAuthenticationToken authentication = converter.convert(jwt);

        // Проверяем итоговый набор ролей без дубликатов и с нормализацией префикса ROLE_.
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(grantedAuthority -> grantedAuthority.getAuthority())
                .collect(Collectors.toSet());
        assertEquals(Set.of("ROLE_ADMIN", "ROLE_OWNER"), authorities);
    }
}
