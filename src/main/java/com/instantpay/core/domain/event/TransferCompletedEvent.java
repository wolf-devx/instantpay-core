package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Evento disparado quando uma transferência é completada com sucesso.
 *
 * <p>Publicado no RabbitMQ para processamento assíncrono de notificações.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TransferCompletedEvent(
        UUID eventId,
        Instant occurredAt,
        String correlationId,
        String eventType,

        // Payload
        UUID transferId,
        UUID payerWalletId,
        UUID payeeWalletId,
        BigDecimal amount,
        String description,
        String payerDocument,
        String payeeDocument,
        Instant completedAt
) implements DomainEvent {

    @JsonCreator
    public TransferCompletedEvent(
            @JsonProperty("transferId") UUID transferId,
            @JsonProperty("payerWalletId") UUID payerWalletId,
            @JsonProperty("payeeWalletId") UUID payeeWalletId,
            @JsonProperty("amount") BigDecimal amount,
            @JsonProperty("description") String description,
            @JsonProperty("payerDocument") String payerDocument,
            @JsonProperty("payeeDocument") String payeeDocument,
            @JsonProperty("completedAt") Instant completedAt,
            @JsonProperty("correlationId") String correlationId) {
        this(UUID.randomUUID(), Instant.now(), correlationId, "TransferCompletedEvent",
                transferId, payerWalletId, payeeWalletId, amount, description,
                payerDocument, payeeDocument, completedAt);
    }

    @Override
    public UUID getEventId() {
        return eventId;
    }

    @Override
    public Instant getOccurredAt() {
        return occurredAt;
    }

    @Override
    public String getCorrelationId() {
        return correlationId;
    }

    @Override
    public String getEventType() {
        return eventType;
    }

    @Override
    @JsonIgnore
    public Object getPayload() {
        return this;
    }
}