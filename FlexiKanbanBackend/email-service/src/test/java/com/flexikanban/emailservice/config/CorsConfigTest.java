package com.flexikanban.emailservice.config;

import com.flexikanban.emailservice.WebSecurityConfig;
import com.flexikanban.emailservice.controller.EmailController;
import com.flexikanban.emailservice.kafka.EmailKafkaProducer;
import com.flexikanban.emailservice.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Тесты CORS-конфигурации email-сервиса.
 */
@WebMvcTest(controllers = EmailController.class)
@Import({WebSecurityConfig.class, CorsConfig.class})
@TestPropertySource(properties = {
        "cors.allowed-origins=https://allowed.example,http://localhost:3000"
})
class CorsConfigTest {

    /**
     * MVC-клиент для проверки preflight запросов.
     */
    @Autowired
    private MockMvc mockMvc;

    /**
     * Заглушка SMTP-сервиса для поднятия контроллера.
     */
    @MockBean
    private EmailService emailService;
    /**
     * Заглушка Kafka-продюсера для поднятия контроллера.
     */
    @MockBean
    private EmailKafkaProducer emailKafkaProducer;

    /**
     * Проверяет успешный CORS preflight для разрешённого origin.
     */
    @Test
    void preflightRequestForAllowedOriginReturnsCorsHeaders() throws Exception {
        mockMvc.perform(
                        options("/api/email/send")
                                .header(HttpHeaders.ORIGIN, "https://allowed.example")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                )
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://allowed.example"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    /**
     * Проверяет отклонение CORS preflight для origin вне allow-list.
     */
    @Test
    void preflightRequestForDisallowedOriginIsRejected() throws Exception {
        mockMvc.perform(
                        options("/api/email/send")
                                .header(HttpHeaders.ORIGIN, "https://blocked.example")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                )
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
