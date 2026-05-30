package com.flexikanban.userservice.outbox;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutboxEventTest {

    @Test
    void prepareForSaveRejectsNegativeRetries() {
        OutboxEvent event = OutboxEvent.builder()
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-1")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(-1)
                .build();

        IllegalStateException ex = assertThrows(IllegalStateException.class, event::prepareForSave);

        assertTrue(
                ex.getMessage().contains("не может быть отрицательным"),
                "expected.message.contains='не может быть отрицательным' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    @Test
    void prepareForSaveInitializesTimestamps() {
        OutboxEvent event = OutboxEvent.builder()
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-1")
                .type(OutboxEventType.CREATED)
                .status(OutboxStatus.PENDING)
                .retries(0)
                .build();

        event.prepareForSave();

        assertNotNull(event.getCreatedAt(), "expected.createdAt!=null actual.createdAt=null");
        assertNotNull(event.getUpdatedAt(), "expected.updatedAt!=null actual.updatedAt=null");
    }

    @Test
    void getPayloadAfterThrowsClearExceptionForBrokenBase64() {
        OutboxEvent event = OutboxEvent.builder()
                .id(42L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-1")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(0)
                .payloadAfterBase64("%%%")
                .build();

        IllegalStateException ex = assertThrows(IllegalStateException.class, event::getPayloadAfter);

        assertTrue(
                ex.getMessage().contains("payload_after"),
                "expected.message.contains='payload_after' actual.message='%s'".formatted(ex.getMessage())
        );
    }
}
