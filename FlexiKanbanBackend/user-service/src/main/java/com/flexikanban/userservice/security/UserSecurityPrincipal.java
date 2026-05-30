package com.flexikanban.userservice.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

/**
 * Расширенный security principal для user-service.
 *
 * <p>Назначение этого класса простое:
 * он хранит не только стандартные данные Spring Security,
 * но и те поля, которые уже были загружены из базы и нужны дальше
 * сразу после успешной аутентификации.</p>
 *
 * <p>Это позволяет:
 * <ul>
 *   <li>не делать лишние повторные запросы в БД;</li>
 *   <li>передавать важный контекст по цепочке аутентификации;</li>
 *   <li>держать security-логику в одном предсказуемом месте.</li>
 * </ul>
 * </p>
 */
public class UserSecurityPrincipal extends User {

    /**
     * Внутренний UUID пользователя.
     *
     * <p>Нужен downstream-коду для формирования JWT и служебного контекста,
     * чтобы не искать пользователя повторно по email.</p>
     */
    private final UUID userId;

    /**
     * Флаг безопасного режима пользователя.
     *
     * <p>Этот признак используется при выдаче access token
     * и влияет на поведение downstream-сервисов.</p>
     */
    private final boolean safeMode;

    /**
     * Индивидуальная соль пользователя.
     *
     * <p>Она уже известна в момент загрузки пользователя,
     * поэтому безопаснее и дешевле передать её дальше в principal,
     * чем снова читать из базы внутри AuthenticationProvider.</p>
     */
    private String salt;

    /**
     * Создаёт расширенный principal с уже подготовленным доменным контекстом.
     *
     * @param username email пользователя
     * @param password хэш пароля из хранилища
     * @param salt индивидуальная соль пользователя
     * @param userId внутренний UUID пользователя
     * @param safeMode флаг безопасного режима
     * @param authorities набор security-ролей Spring
     */
    public UserSecurityPrincipal(
            String username,
            String password,
            String salt,
            UUID userId,
            boolean safeMode,
            Collection<? extends GrantedAuthority> authorities
    ) {
        super(username, password, true, true, true, true, authorities);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.safeMode = safeMode;
        this.salt = salt == null ? "" : salt;
    }

    /**
     * @return внутренний UUID пользователя
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * @return признак включённого safe mode
     */
    public boolean isSafeMode() {
        return safeMode;
    }

    /**
     * @return индивидуальная соль пользователя
     */
    public String getSalt() {
        return salt;
    }

    /**
     * Очищает чувствительные данные после завершения аутентификации.
     *
     * <p>Spring Security умеет стирать пароль через родительский класс,
     * а здесь мы дополнительно зануляем соль, чтобы она не жила дольше,
     * чем это реально нужно для проверки логина.</p>
     */
    @Override
    public void eraseCredentials() {
        super.eraseCredentials();
        this.salt = "";
    }
}
