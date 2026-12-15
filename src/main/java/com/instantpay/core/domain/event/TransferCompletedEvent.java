package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.TransferStatus;
import lombok.Value;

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
@Value
public class TransferCompletedEvent implements DomainEvent {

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
    String payerDocument; // CPF/CNPJ do pagador (mascarado para logs)
    String payeeDocument; // CPF/CNPJ do recebedor (mascarado para logs)
    Instant completedAt;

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
        this.eventId = UUID.randomUUID();
        this.occurredAt = Instant.now();
        this.correlationId = correlationId;
        this.eventType = "TransferCompletedEvent";
        this.transferId = transferId;
        this.payerWalletId = payerWalletId;
        this.payeeWalletId = payeeWalletId;
        this.amount = amount;
        this.description = description;
        this.payerDocument = payerDocument;
        this.payeeDocument = payeeDocument;
        this.completedAt = completedAt;
    }

    @Override
    public Object getPayload() {
        return this;
    }
}