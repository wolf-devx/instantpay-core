package com.instantpay.core.infrastructure.messaging.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.instantpay.core.application.port.out.EventPublisherPort;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.domain.model.OutboxStatus;
import com.instantpay.core.domain.repository.OutboxRepository;
import com.instantpay.core.infrastructure.messaging.rabbitmq.RabbitMQConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes do {@link OutboxPublisher}: publica no broker, reagenda em caso de
 * falha e marca como FAILED quando as tentativas se esgotam.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("OutboxPublisher - Publicação do Outbox")
class OutboxPublisherTest {

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private EventPublisherPort eventPublisher;

    private OutboxPublisher publisher;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws Exception {
        // Em produção o ObjectMapper do Spring já registra o JavaTimeModule
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        publisher = new OutboxPublisher(outboxRepository, eventPublisher, objectMapper);
        ReflectionTestUtils.setField(publisher, "enabled", true);
        ReflectionTestUtils.setField(publisher, "batchSize", 10);
        ReflectionTestUtils.setField(publisher, "maxAttempts", 3);
        ReflectionTestUtils.setField(publisher, "backoffInitialMs", 1000L);
        ReflectionTestUtils.setField(publisher, "backoffMaxMs", 60000L);
        ReflectionTestUtils.setField(publisher, "lockTimeoutMs", 60000L);
    }

    @Test
    @DisplayName("Deve publicar o evento e marcá-lo como PUBLISHED")
    void shouldPublishAndMarkAsPublished() throws Exception {
        // Given
        OutboxEvent event = outboxEvent(TransferCompletedEvent.class, 1);
        when(outboxRepository.claimPending(any(Instant.class), anyInt(), any(Instant.class)))
                .thenReturn(List.of(event));

        // When
        publisher.publishPendingEvents();

        // Then
        verify(eventPublisher).publish(eq(RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE),
                any(TransferCompletedEvent.class),
                eq(RabbitMQConfig.TRANSFER_COMPLETED_ROUTING_KEY));
        verify(outboxRepository).markPublished(eq(event.getId()), any(Instant.class));
        verify(outboxRepository, never()).markRetry(any(), anyString(), any());
    }

    @Test
    @DisplayName("Deve reagendar com backoff quando a publicação falha")
    void shouldRetryWhenPublishFails() throws Exception {
        // Given
        OutboxEvent event = outboxEvent(TransferCompletedEvent.class, 1);
        when(outboxRepository.claimPending(any(Instant.class), anyInt(), any(Instant.class)))
                .thenReturn(List.of(event));
        doThrow(new RuntimeException("broker indisponível"))
                .when(eventPublisher).publish(anyString(), any(), anyString());

        // When
        publisher.publishPendingEvents();

        // Then
        verify(outboxRepository).markRetry(eq(event.getId()), anyString(), any(Instant.class));
        verify(outboxRepository, never()).markPublished(any(), any());
    }

    @Test
    @DisplayName("Deve marcar como FAILED quando as tentativas se esgotam")
    void shouldMarkAsFailedWhenAttemptsExhausted() throws Exception {
        // Given - já na última tentativa
        OutboxEvent event = outboxEvent(TransferCompletedEvent.class, 3);
        when(outboxRepository.claimPending(any(Instant.class), anyInt(), any(Instant.class)))
                .thenReturn(List.of(event));
        doThrow(new RuntimeException("broker indisponível"))
                .when(eventPublisher).publish(anyString(), any(), any());

        // When
        publisher.publishPendingEvents();

        // Then
        verify(outboxRepository).markFailed(eq(event.getId()), anyString());
        verify(outboxRepository, never()).markRetry(any(), anyString(), any());
    }

    @Test
    @DisplayName("Não deve publicar quando não há eventos pendentes")
    void shouldNotPublishWhenNoPendingEvents() {
        // Given
        when(outboxRepository.claimPending(any(Instant.class), anyInt(), any(Instant.class)))
                .thenReturn(List.of());

        // When
        publisher.publishPendingEvents();

        // Then
        verify(eventPublisher, never()).publish(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("Não deve publicar eventos de tipo não permitido")
    void shouldRejectUntrustedEventType() throws Exception {
        // Given
        OutboxEvent event = outboxEvent(TransferCompletedEvent.class, 1);
        event.setEventType("com.outro.pacote.EventoQualquer");
        when(outboxRepository.claimPending(any(Instant.class), anyInt(), any(Instant.class)))
                .thenReturn(List.of(event));

        // When
        publisher.publishPendingEvents();

        // Then
        verify(eventPublisher, never()).publish(anyString(), any(), anyString());
        verify(outboxRepository).markRetry(eq(event.getId()), anyString(), any(Instant.class));
    }

    private OutboxEvent outboxEvent(Class<?> type, int attempts) throws Exception {
        TransferCompletedEvent event = new TransferCompletedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "Pagamento", "12345678901", "12345678000195",
                "payer@email.com", "payee@email.com", Instant.now(), UUID.randomUUID().toString());

        OutboxEvent outboxEvent = new OutboxEvent(
                UUID.randomUUID(),
                type.getName(),
                RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE,
                RabbitMQConfig.TRANSFER_COMPLETED_ROUTING_KEY,
                objectMapper.writeValueAsString(event),
                Instant.now()
        );
        outboxEvent.setStatus(OutboxStatus.PROCESSING);
        outboxEvent.setAttempts(attempts);
        return outboxEvent;
    }
}
