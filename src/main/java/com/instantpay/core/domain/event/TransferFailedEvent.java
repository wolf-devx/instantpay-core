package com.instantpay.core.domain.event;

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
        String payerEmail,
        String payeeEmail,
        Instant failedAt
) implements DomainEvent {

    /**
     * Construtor de conveniência: gera a identidade do evento.
     *
     * <p>Deliberadamente <strong>não</strong> anotado com {@code @JsonCreator}:
     * a desserialização usa o construtor canônico do record, preservando
     * {@code eventId}/{@code occurredAt}/{@code eventType} entre produtor e
     * consumidor (essenciais para rastreabilidade e deduplicação de e-mails).
     */
    public TransferFailedEvent(
            UUID transferId,
            UUID payerWalletId,
            UUID payeeWalletId,
            BigDecimal amount,
            String description,
            String failureReason,
            String payerDocument,
            String payeeDocument,
            String payerEmail,
            String payeeEmail,
            Instant failedAt,
            String correlationId) {
        this(UUID.randomUUID(), Instant.now(), correlationId, "TransferFailedEvent",
                transferId, payerWalletId, payeeWalletId, amount, description,
                failureReason, payerDocument, payeeDocument, payerEmail, payeeEmail, failedAt);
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
}
