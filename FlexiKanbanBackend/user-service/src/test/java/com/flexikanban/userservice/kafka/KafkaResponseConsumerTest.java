package com.flexikanban.userservice.kafka;

import com.flexikanban.userservice.outbox.OutboxEvent;
import com.flexikanban.userservice.outbox.OutboxAggregateType;
import com.flexikanban.userservice.outbox.OutboxRepository;
import com.flexikanban.userservice.outbox.OutboxEventType;
import com.flexikanban.userservice.outbox.OutboxStatus;
import com.flexikanban.userservice.proto.Ack;
import com.flexikanban.userservice.proto.AckStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaResponseConsumerTest {

    private static final String ACK_COUNTER_METRIC = "flexikanban_user_service_kafka_ack_total";

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private Acknowledgment acknowledgment;

    private SimpleMeterRegistry meterRegistry;
    private KafkaResponseConsumer kafkaResponseConsumer;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        kafkaResponseConsumer = new KafkaResponseConsumer(outboxRepository, meterRegistry);
    }

    @AfterEach
    void tearDown() {
        meterRegistry.close();
    }

    @Test
    void handleResponseDeletesEventForSuccessAck() {
        OutboxEvent event = buildEvent(42L, OutboxStatus.SENT);
        when(outboxRepository.findById(42L)).thenReturn(Optional.of(event));
        when(outboxRepository.deleteByIdAndStatus(42L, OutboxStatus.SENT)).thenReturn(1);

        kafkaResponseConsumer.handleResponse(buildAck("42", AckStatus.ACK_STATUS_SUCCESS), acknowledgment);

        verify(outboxRepository).deleteByIdAndStatus(42L, OutboxStatus.SENT);
        verify(acknowledgment).acknowledge();
        assertEquals(1.0, counterValue("success"),
                "expected.metric.success=1.0 actual.metric.success=%s".formatted(counterValue("success")));
    }

    @Test
    void handleResponseAcknowledgesInvalidEventIdWithoutRepositoryMutation() {
        kafkaResponseConsumer.handleResponse(buildAck("not-a-long", AckStatus.ACK_STATUS_SUCCESS), acknowledgment);

        verify(acknowledgment).acknowledge();
        verifyNoInteractions(outboxRepository);
        assertEquals(1.0, counterValue("invalid_event_id"),
                "expected.metric.invalid_event_id=1.0 actual.metric.invalid_event_id=%s".formatted(counterValue("invalid_event_id")));
    }

    @Test
    void handleResponseSkipsDuplicateFailedAckWithoutRollback() {
        OutboxEvent event = buildEvent(42L, OutboxStatus.FAILED);
        when(outboxRepository.findById(42L)).thenReturn(Optional.of(event));

        kafkaResponseConsumer.handleResponse(buildAck("42", AckStatus.ACK_STATUS_FAILED), acknowledgment);

        verify(outboxRepository, never()).save(any());
        verify(outboxRepository, never()).delete(any());
        verify(acknowledgment).acknowledge();
        assertEquals(1.0, counterValue("duplicate_failed_ignored"),
                "expected.metric.duplicate_failed_ignored=1.0 actual.metric.duplicate_failed_ignored=%s".formatted(counterValue("duplicate_failed_ignored")));
    }

    @Test
    void handleResponseMarksEventAsFailedWithoutRollbackForFirstFailedAck() {
        OutboxEvent event = buildEvent(42L, OutboxStatus.SENT);
        when(outboxRepository.findById(42L)).thenReturn(Optional.of(event));
        when(outboxRepository.markAsFailedIfCurrent(eq(42L), eq(OutboxStatus.SENT), eq(OutboxStatus.FAILED), any()))
                .thenReturn(1);

        kafkaResponseConsumer.handleResponse(buildAck("42", AckStatus.ACK_STATUS_FAILED), acknowledgment);

        verify(outboxRepository).markAsFailedIfCurrent(eq(42L), eq(OutboxStatus.SENT), eq(OutboxStatus.FAILED), any());
        verify(acknowledgment).acknowledge();
        assertEquals(OutboxStatus.FAILED, event.getStatus(),
                "expected.status=FAILED actual.status=%s".formatted(event.getStatus()));
        assertEquals(1, event.getRetries(),
                "expected.retries=1 actual.retries=%s".formatted(event.getRetries()));
        assertEquals(1.0, counterValue("failed"),
                "expected.metric.failed=1.0 actual.metric.failed=%s".formatted(counterValue("failed")));
    }

    @Test
    void handleResponseAcknowledgesUnknownStatusWithoutStateChanges() {
        kafkaResponseConsumer.handleResponse(buildAckWithRawStatusValue("42", 99), acknowledgment);

        verify(acknowledgment).acknowledge();
        verifyNoInteractions(outboxRepository);
        assertEquals(1.0, counterValue("invalid_status"),
                "expected.metric.invalid_status=1.0 actual.metric.invalid_status=%s".formatted(counterValue("invalid_status")));
    }

    @Test
    void handleResponseIgnoresSuccessAckWhenEventIsNotSent() {
        OutboxEvent event = buildEvent(42L, OutboxStatus.PROCESSING);
        when(outboxRepository.findById(42L)).thenReturn(Optional.of(event));

        kafkaResponseConsumer.handleResponse(buildAck("42", AckStatus.ACK_STATUS_SUCCESS), acknowledgment);

        verify(outboxRepository, never()).deleteByIdAndStatus(any(), any());
        verify(acknowledgment).acknowledge();
        assertEquals(1.0, counterValue("unexpected_success_status"),
                "expected.metric.unexpected_success_status=1.0 actual.metric.unexpected_success_status=%s".formatted(counterValue("unexpected_success_status")));
    }

    @Test
    void handleResponseIgnoresFailedAckWhenEventIsNotSent() {
        OutboxEvent event = buildEvent(42L, OutboxStatus.PROCESSING);
        when(outboxRepository.findById(42L)).thenReturn(Optional.of(event));

        kafkaResponseConsumer.handleResponse(buildAck("42", AckStatus.ACK_STATUS_FAILED), acknowledgment);

        verify(outboxRepository, never()).markAsFailedIfCurrent(any(), any(), any(), any());
        verify(acknowledgment).acknowledge();
        assertEquals(1.0, counterValue("unexpected_failed_status"),
                "expected.metric.unexpected_failed_status=1.0 actual.metric.unexpected_failed_status=%s".formatted(counterValue("unexpected_failed_status")));
    }

    private double counterValue(String result) {
        return meterRegistry.get(ACK_COUNTER_METRIC)
                .tag("result", result)
                .counter()
                .count();
    }

    private static byte[] buildAck(String eventId, AckStatus status) {
        return Ack.newBuilder()
                .setEventId(eventId)
                .setStatus(status)
                .build()
                .toByteArray();
    }

    private static byte[] buildAckWithRawStatusValue(String eventId, int statusValue) {
        return Ack.newBuilder()
                .setEventId(eventId)
                .setStatusValue(statusValue)
                .build()
                .toByteArray();
    }

    private static OutboxEvent buildEvent(Long eventId, OutboxStatus status) {
        OutboxEvent event = new OutboxEvent();
        event.setId(eventId);
        event.setAggregateType(OutboxAggregateType.USER);
        event.setAggregateId("00000000-0000-0000-0000-000000000042");
        event.setType(OutboxEventType.UPDATED);
        event.setStatus(status);
        return event;
    }
}
