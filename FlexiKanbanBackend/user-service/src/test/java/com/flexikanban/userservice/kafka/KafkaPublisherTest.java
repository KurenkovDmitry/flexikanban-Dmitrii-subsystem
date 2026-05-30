package com.flexikanban.userservice.kafka;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaPublisherTest {

    private static final String PUBLISH_COUNTER_METRIC = "flexikanban_user_service_kafka_publish_total";
    private static final Executor DIRECT_EXECUTOR = Runnable::run;

    @Mock
    private KafkaTemplate<String, byte[]> kafkaTemplate;

    @Mock
    private KafkaOperations<String, byte[]> kafkaOperations;

    private SimpleMeterRegistry meterRegistry;
    private KafkaPublisher kafkaPublisher;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        kafkaPublisher = new KafkaPublisher(kafkaTemplate, meterRegistry, DIRECT_EXECUTOR, 1000L);
    }

    @AfterEach
    void tearDown() {
        meterRegistry.close();
    }

    @Test
    void sendInvokesSuccessCallbackAndRecordsMetric() {
        byte[] payload = new byte[]{1, 2, 3};
        stubTransactionalExecution(CompletableFuture.completedFuture(mock(SendResult.class)));

        AtomicBoolean successCalled = new AtomicBoolean(false);
        AtomicReference<Throwable> failureRef = new AtomicReference<>();

        CompletableFuture<Void> publishFuture =
                kafkaPublisher.sendAsync("user-sync-topic", "42", payload, () -> successCalled.set(true), failureRef::set);

        verify(kafkaOperations).send("user-sync-topic", "42", payload);
        assertTrue(publishFuture.isDone(), "expected.publishFutureDone=true actual=false");
        assertTrue(successCalled.get(), "expected.successCallback=true actual.successCallback=false");
        assertNull(failureRef.get(), "expected.failureCallbackThrowable=null actual.failureCallbackThrowable=%s".formatted(failureRef.get()));
        assertEquals(1.0, counterValue("success"),
                "expected.metric.success=1.0 actual.metric.success=%s".formatted(counterValue("success")));
    }

    @Test
    void sendInvokesFailureCallbackWithThrowableAndRecordsMetric() {
        CompletableFuture<SendResult<String, byte[]>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new TimeoutException("broker timeout"));
        stubTransactionalExecution(failedFuture);

        AtomicReference<Throwable> failureRef = new AtomicReference<>();

        CompletableFuture<Void> publishFuture =
                kafkaPublisher.sendAsync("user-sync-topic", "42", new byte[]{9}, null, failureRef::set);

        Throwable failure = failureRef.get();
        assertTrue(publishFuture.isCompletedExceptionally(),
                "expected.publishFutureCompletedExceptionally=true actual=false");
        assertInstanceOf(IllegalStateException.class, failure,
                "expected.failureType=IllegalStateException actual.failureType=%s".formatted(failure == null ? null : failure.getClass().getName()));
        assertEquals("Kafka send failed", failure.getMessage(),
                "expected.failureMessage=Kafka send failed actual.failureMessage=%s".formatted(failure.getMessage()));
        assertEquals(1.0, counterValue("failure"),
                "expected.metric.failure=1.0 actual.metric.failure=%s".formatted(counterValue("failure")));
    }

    @Test
    void sendRejectsBlankTopicBeforeKafkaCall() {
        AtomicReference<Throwable> failureRef = new AtomicReference<>();

        CompletableFuture<Void> publishFuture =
                kafkaPublisher.sendAsync("   ", "42", new byte[]{1}, null, failureRef::set);

        verifyNoInteractions(kafkaTemplate, kafkaOperations);
        assertTrue(publishFuture.isCompletedExceptionally(),
                "expected.publishFutureCompletedExceptionally=true actual=false");
        assertInstanceOf(IllegalArgumentException.class, failureRef.get(),
                "expected.failureType=IllegalArgumentException actual.failureType=%s".formatted(failureRef.get() == null ? null : failureRef.get().getClass().getName()));
        assertEquals(1.0, counterValue("failure"),
                "expected.metric.failure=1.0 actual.metric.failure=%s".formatted(counterValue("failure")));
    }

    private double counterValue(String result) {
        return meterRegistry.get(PUBLISH_COUNTER_METRIC)
                .tag("result", result)
                .counter()
                .count();
    }

    private void stubTransactionalExecution(CompletableFuture<SendResult<String, byte[]>> future) {
        when(kafkaOperations.send(anyString(), anyString(), any(byte[].class))).thenReturn(future);

        // Имитируем поведение KafkaTemplate: он вызывает callback внутри транзакционного контекста.
        when(kafkaTemplate.executeInTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            KafkaOperations.OperationsCallback<String, byte[], Void> callback = invocation.getArgument(0);
            return callback.doInOperations(kafkaOperations);
        });
    }
}
