package com.flexikanban.userservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Objects;

/**
 * DTO-ответ со списком активных сессий пользователя.
 *
 * <p>Наружу отдаём не только сами сессии,
 * но и сервисные ограничения, чтобы frontend мог объяснить пользователю,
 * сколько параллельных сессий разрешено системой.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSessionsResponse {

    /**
     * Признак успешного чтения списка сессий.
     */
    private boolean success;

    /**
     * Человекочитаемое сообщение для UI.
     */
    private String message;

    /**
     * Машинно-читаемый код результата.
     */
    private String code;

    /**
     * Текущее количество активных сессий пользователя.
     */
    private int activeSessionCount;

    /**
     * Максимально разрешённое число параллельных сессий.
     */
    private int maxActiveSessions;

    /**
     * Детали активных сессий пользователя.
     */
    private List<UserSessionResponse> sessions;

    /**
     * Собирает успешный ответ со списком сессий.
     */
    public static UserSessionsResponse success(List<UserSessionResponse> sessions, int maxActiveSessions) {
        List<UserSessionResponse> safeSessions = sessions == null ? List.of() : List.copyOf(sessions);
        return UserSessionsResponse.builder()
                .success(true)
                .message("Активные сессии успешно загружены")
                .code("ACTIVE_SESSIONS_LOADED")
                .activeSessionCount(calculateActiveSessionCount(safeSessions))
                .maxActiveSessions(maxActiveSessions)
                .sessions(safeSessions)
                .build();
    }

    private static int calculateActiveSessionCount(List<UserSessionResponse> sessions) {
        return (int) sessions.stream()
                .filter(Objects::nonNull)
                .count();
    }
}
