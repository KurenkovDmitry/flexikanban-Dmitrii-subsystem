package com.flexikanban.userservice.outbox;

/**
 * Допустимые типы агрегатов, которые user-service публикует через outbox.
 *
 * <p>Пока сервис пишет только события по пользователям,
 * но enum нужен, чтобы не держать по коду «магические» строки и не терять
 * тип агрегата в самой таблице outbox.</p>
 */
public enum OutboxAggregateType {

    /**
     * Событие относится к пользовательскому агрегату {@code AppUser}.
     */
    USER
}
