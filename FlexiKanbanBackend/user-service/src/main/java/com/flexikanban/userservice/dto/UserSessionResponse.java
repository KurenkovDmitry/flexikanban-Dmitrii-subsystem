package com.flexikanban.userservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO одной активной пользовательской сессии.
 *
 * <p>Назначение:
 * этот объект описывает одну browser/device-сессию аккаунта,
 * которую можно показать в UI и при необходимости завершить.</p>
 *
 * <p>Важно:
 * DTO не раскрывает сам refresh token и любые другие секреты.
 * Наружу уходит только безопасная metadata сессии.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSessionResponse {

    /**
     * Стабильный идентификатор session-записи.
     *
     * <p>Именно этот id frontend использует,
     * когда пользователь хочет завершить конкретную сессию.</p>
     */
    private UUID id;

    /**
     * Время создания сессии.
     */
    private Instant createdAt;

    /**
     * Последний момент активности сессии.
     *
     * <p>Сейчас обновляется при refresh token rotation.</p>
     */
    private Instant lastUsedAt;

    /**
     * Время истечения текущего refresh token этой сессии.
     */
    private Instant expiresAt;

    /**
     * Человекочитаемая подсказка о браузере/клиенте.
     *
     * <p>Поле строится из user-agent и не является фактором доверия.
     * Это только удобная подпись для UI.</p>
     */
    private String client;

    /**
     * Признак того, что это текущая сессия того браузера,
     * из которого пришёл запрос к API.
     */
    private boolean current;

    /**
     * Сколько refresh-сессий было агрегировано в этот элемент.
     *
     * <p>Поле полезно для UI устройства/сессии, когда один и тот же клиент
     * несколько раз логинился с одинаковым user-agent.</p>
     */
    private int sessionCount;
}
