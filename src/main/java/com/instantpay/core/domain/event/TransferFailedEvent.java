package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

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
@Value
public class TransferFailedEvent implements DomainEvent {

    UUID eventId;
    Instant occurredAt;
    String correlationId;
    String eventType;

    // Payload
    UUID transferId;
    UUID payerWalletId;
    UUID payeeWalletId;
    BigDecimal amount;
    String description;
    String failureReason;
    String payerDocument; // CPF/CNPJ do pagador (mascarado para logs)
    String payeeDocument; // CPF/CNPJ do recebedor (mascarado para logs)
    Instant failedAt;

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
        this.eventId = UUID.randomUUID();
        this.occurredAt = Instant.now();
        this.correlationId = correlationId;
        this.eventType = "TransferFailedEvent";
        this.transferId = transferId;
        this.payerWalletId = payerWalletId;
        this.payeeWalletId = payeeWalletId;
        this.amount = amount;
        this.description = description;
        this.failureReason = failureReason;
        this.payerDocument = payerDocument;
        this.payeeDocument = payeeDocument;
        this.failedAt = failedAt;
    }

    @Override
    public Object getPayload() {
        return this;
    }
}