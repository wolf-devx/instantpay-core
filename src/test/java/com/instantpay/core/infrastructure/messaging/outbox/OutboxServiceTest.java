package com.instantpay.core.infrastructure.messaging.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.instantpay.core.application.port.out.OutboxPort;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.domain.model.OutboxStatus;
import com.instantpay.core.domain.repository.OutboxRepository;
import com.instantpay.core.infrastructure.messaging.rabbitmq.RabbitMQConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes do {@link OutboxService}: grava o evento na outbox com o destino correto.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OutboxService - Outbox Transacional")
class OutboxServiceTest {

    @Mock
    private OutboxRepository outboxRepository;

    private OutboxService outboxService;

    @BeforeEach
    void setUp() {
        // Em produção o ObjectMapper do Spring já registra o JavaTimeModule
        outboxService = new OutboxService(outboxRepository, objectMapper());
    }

    private ObjectMapper objectMapper() {
        return new ObjectMapper().registerModule(new JavaTimeModule());
    }

    @Test
    @DisplayName("Deve enfileirar evento de transferência completada no exchange de transferências")
    void shouldQueueTransferCompletedEvent() {
        // Given
        TransferCompletedEvent event = new TransferCompletedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "Pagamento", "12345678901", "12345678000195",
                "payer@email.com", "payee@email.com", Instant.now(), UUID.randomUUID().toString());

        // When
        outboxService.enqueue(event, OutboxPort.Destination.TRANSFER_COMPLETED);

        // Then
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());

        OutboxEvent saved = captor.getValue();
        assertThat(saved.getEventType()).isEqualTo(TransferCompletedEvent.class.getName());
        assertThat(saved.getExchange()).isEqualTo(RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE);
        assertThat(saved.getRoutingKey()).isEqualTo(RabbitMQConfig.TRANSFER_COMPLETED_ROUTING_KEY);
        assertThat(saved.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(saved.getPayload()).contains("payer@email.com").contains("payee@email.com");
    }

    @Test
    @DisplayName("Deve enfileirar evento de falha com a routing key de falha")
    void shouldQueueTransferFailedEvent() {
        // Given
        TransferFailedEvent event = new TransferFailedEvent(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "Pagamento", "Motivo", "12345678901", "12345678000195",
                "payer@email.com", "payee@email.com", Instant.now(), UUID.randomUUID().toString());

        // When
        outboxService.enqueue(event, OutboxPort.Destination.TRANSFER_FAILED);

        // Then
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());

        OutboxEvent saved = captor.getValue();
        assertThat(saved.getExchange()).isEqualTo(RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE);
        assertThat(saved.getRoutingKey()).isEqualTo(RabbitMQConfig.TRANSFER_FAILED_ROUTING_KEY);
    }

    @Test
    @DisplayName("Deve enfileirar evento de usuário criado no exchange de notificações")
    void shouldQueueUserCreatedEvent() {
        // Given
        UserCreatedEvent event = new UserCreatedEvent(
                UUID.randomUUID(), "12345678901", "joao@email.com", "João Silva",
                com.instantpay.core.domain.model.UserType.COMMON, UUID.randomUUID(),
                UUID.randomUUID().toString());

        // When
        outboxService.enqueue(event, OutboxPort.Destination.USER_CREATED);

        // Then
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());

        OutboxEvent saved = captor.getValue();
        assertThat(saved.getExchange()).isEqualTo(RabbitMQConfig.NOTIFICATION_EVENTS_EXCHANGE);
        assertThat(saved.getRoutingKey()).isEqualTo(RabbitMQConfig.NOTIFICATION_EMAIL_SEND_ROUTING_KEY);
    }

    @Test
    @DisplayName("Deve falhar a operação quando o evento não pode ser serializado")
    void shouldFailWhenEventCannotBeSerialized() throws Exception {
        // Given - ObjectMapper que falha na serialização
        ObjectMapper brokenMapper = mock(ObjectMapper.class);
        when(brokenMapper.writeValueAsString(any())).thenThrow(new JsonProcessingException("boom") { });
        OutboxService service = new OutboxService(outboxRepository, brokenMapper);

        UserCreatedEvent event = new UserCreatedEvent(
                UUID.randomUUID(), "12345678901", "joao@email.com", "João Silva",
                com.instantpay.core.domain.model.UserType.COMMON, UUID.randomUUID(),
                UUID.randomUUID().toString());

        // When & Then
        assertThatThrownBy(() -> service.enqueue(event, OutboxPort.Destination.USER_CREATED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Falha ao serializar evento");
    }
}
