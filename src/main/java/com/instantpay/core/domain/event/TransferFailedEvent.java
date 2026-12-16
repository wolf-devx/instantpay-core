package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Evento disparado quando uma transferência falha.
 *
 * <p>Publicado no RabbitMQ para processamento assíncrono de notificações de falha.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TransferFailedEvent(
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
        String failureReason,
        String payerDocument,
        String payeeDocument,
        Instant failedAt
) implements DomainEvent {

    @JsonCreator
    public TransferFailedEvent(
            @JsonProperty("transferId") UUID transferId,
            @JsonProperty("payerWalletId") UUID payerWalletId,
            @JsonProperty("payeeWalletId") UUID payeeWalletId,
            @JsonProperty("amount") BigDecimal amount,
            @JsonProperty("description") String description,
            @JsonProperty("failureReason") String failureReason,
            @JsonProperty("payerDocument") String payerDocument,
            @JsonProperty("payeeDocument") String payeeDocument,
            @JsonProperty("failedAt") Instant failedAt,
            @JsonProperty("correlationId") String correlationId) {
        this(UUID.randomUUID(), Instant.now(), correlationId, "TransferFailedEvent",
                transferId, payerWalletId, payeeWalletId, amount, description,
                failureReason, payerDocument, payeeDocument, failedAt);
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