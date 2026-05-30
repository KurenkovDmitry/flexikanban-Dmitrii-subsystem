package com.flexikanban.userservice.outbox;

/**
 * Допустимые типы outbox-событий по пользовательскому агрегату.
 */
public enum OutboxEventType {

    /**
     * Создание нового агрегата.
     */
    CREATED,

    /**
     * Изменение уже существующего агрегата.
     */
    UPDATED,

    /**
     * Удаление агрегата.
     */
    DELETED
}
