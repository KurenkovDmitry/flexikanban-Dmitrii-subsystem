package com.flexikanban.userservice.config;

import net.devh.boot.grpc.server.security.authentication.BasicGrpcAuthenticationReader;
import net.devh.boot.grpc.server.security.authentication.GrpcAuthenticationReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурация security reader-а для gRPC.
 *
 * <p>Важно понимать текущее фактическое состояние системы:
 * gRPC security auto-configuration сейчас отключена в `application.yml`,
 * поэтому сам по себе этот бин не делает gRPC endpoint автоматически защищённым.</p>
 *
 * <p>Класс оставлен как явная точка расширения,
 * чтобы переход на полноценную gRPC-аутентификацию был локализован в одном месте.</p>
 */
@Configuration
public class GrpcSecurityConfig {

    /**
     * Создаёт reader для чтения basic credentials из gRPC metadata.
     *
     * <p>Сейчас это скорее подготовленная точка интеграции,
     * чем реально включённый контур защиты.</p>
     */
    @Bean
    public GrpcAuthenticationReader grpcAuthenticationReader() {
        return new BasicGrpcAuthenticationReader();
    }
}
