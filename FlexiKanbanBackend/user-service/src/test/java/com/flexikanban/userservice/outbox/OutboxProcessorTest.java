package com.flexikanban.userservice.outbox;

import com.flexikanban.userservice.kafka.KafkaPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxProcessorTest {

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private KafkaPublisher kafkaPublisher;

    @Test
    void processOutboxUsesConfiguredBatchSizeAndMarksEventAsSent() {
        OutboxEvent event = OutboxEvent.builder()
                .id(100L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-100")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(0)
                .createdAt(Instant.parse("2026-03-28T10:15:30Z"))
                .payloadAfterBase64(java.util.Base64.getEncoder().encodeToString("payload".getBytes(StandardCharsets.UTF_8)))
                .build();

        when(outboxRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any()))
                .thenReturn(List.of(event));
        when(outboxRepository.moveToStatusIfCurrent(eq(100L), eq(OutboxStatus.PENDING), eq(OutboxStatus.PROCESSING), any()))
                .thenReturn(1);
        when(outboxRepository.moveToStatusIfCurrent(eq(100L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.SENT), any()))
                .thenReturn(1);
        doAnswer(invocation -> {
            Runnable onSuccess = invocation.getArgument(3);
            onSuccess.run();
            return java.util.concurrent.CompletableFuture.completedFuture(null);
        }).when(kafkaPublisher).sendAsync(eq("user-sync-topic"), eq("100"), any(), any(), any());

        OutboxProcessor processor = new OutboxProcessor(outboxRepository, kafkaPublisher, "user-sync-topic", 25);

        processor.processOutbox();

        ArgumentCaptor<byte[]> payloadCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(kafkaPublisher).sendAsync(eq("user-sync-topic"), eq("100"), payloadCaptor.capture(), any(), any());
        assertArrayEquals("payload".getBytes(StandardCharsets.UTF_8), payloadCaptor.getValue(),
                "expected.payloadBytes='payload' actual.payloadBytes differ");
        verify(outboxRepository).moveToStatusIfCurrent(eq(100L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.SENT), any());
        verify(outboxRepository).findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), eq(PageRequest.of(0, 25)));
    }

    @Test
    void processOutboxMarksBrokenPayloadAsFailedWithoutCrashingBatch() {
        OutboxEvent brokenEvent = OutboxEvent.builder()
                .id(101L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-101")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(0)
                .createdAt(Instant.parse("2026-03-28T10:15:30Z"))
                .payloadAfterBase64("%%%")
                .build();

        when(outboxRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any()))
                .thenReturn(List.of(brokenEvent));
        when(outboxRepository.moveToStatusIfCurrent(eq(101L), eq(OutboxStatus.PENDING), eq(OutboxStatus.PROCESSING), any()))
                .thenReturn(1);
        when(outboxRepository.markAsFailedIfCurrent(eq(101L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.FAILED), any()))
                .thenReturn(1);

        OutboxProcessor processor = new OutboxProcessor(outboxRepository, kafkaPublisher, "user-sync-topic", 10);

        processor.processOutbox();

        verify(outboxRepository).markAsFailedIfCurrent(eq(101L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.FAILED), any());
    }

    @Test
    void processOutboxMarksEventAsFailedWhenAsyncPublishCallbackReportsFailure() {
        OutboxEvent event = OutboxEvent.builder()
                .id(103L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-103")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(2)
                .createdAt(Instant.parse("2026-03-28T10:15:30Z"))
                .payloadAfterBase64(java.util.Base64.getEncoder().encodeToString("payload".getBytes(StandardCharsets.UTF_8)))
                .build();

        when(outboxRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any()))
                .thenReturn(List.of(event));
        when(outboxRepository.moveToStatusIfCurrent(eq(103L), eq(OutboxStatus.PENDING), eq(OutboxStatus.PROCESSING), any()))
                .thenReturn(1);
        when(outboxRepository.markAsFailedIfCurrent(eq(103L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.FAILED), any()))
                .thenReturn(1);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<Throwable> onFailure = invocation.getArgument(4);
            IllegalStateException failure = new IllegalStateException("broker timeout");
            onFailure.accept(failure);
            return java.util.concurrent.CompletableFuture.failedFuture(failure);
        }).when(kafkaPublisher).sendAsync(eq("user-sync-topic"), eq("103"), any(), any(), any());

        OutboxProcessor processor = new OutboxProcessor(outboxRepository, kafkaPublisher, "user-sync-topic", 10);

        processor.processOutbox();

        verify(kafkaPublisher).sendAsync(eq("user-sync-topic"), eq("103"), any(), any(), any());
        verify(outboxRepository).markAsFailedIfCurrent(eq(103L), eq(OutboxStatus.PROCESSING), eq(OutboxStatus.FAILED), any());
    }

    @Test
    void processOutboxSkipsEventThatWasAlreadyClaimedByAnotherWorker() {
        OutboxEvent event = OutboxEvent.builder()
                .id(102L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId("aggregate-102")
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.PENDING)
                .retries(0)
                .createdAt(Instant.parse("2026-03-28T10:15:30Z"))
                .payloadAfterBase64(java.util.Base64.getEncoder().encodeToString("payload".getBytes(StandardCharsets.UTF_8)))
                .build();

        when(outboxRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any()))
                .thenReturn(List.of(event));
        when(outboxRepository.moveToStatusIfCurrent(eq(102L), eq(OutboxStatus.PENDING), eq(OutboxStatus.PROCESSING), any()))
                .thenReturn(0);

        OutboxProcessor processor = new OutboxProcessor(outboxRepository, kafkaPublisher, "user-sync-topic", 10);

        processor.processOutbox();

        verify(kafkaPublisher, never()).sendAsync(any(), any(), any(), any(), any());
        assertEquals(OutboxStatus.PENDING, event.getStatus(),
                "expected.status=PENDING actual.status=%s".formatted(event.getStatus()));
    }
}
