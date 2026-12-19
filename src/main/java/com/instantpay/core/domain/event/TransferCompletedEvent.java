package com.instantpay.core.domain.event;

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
        String payerEmail,
        String payeeEmail,
        Instant completedAt
) implements DomainEvent {

    /**
     * Construtor de conveniência: gera a identidade do evento.
     *
     * <p>Deliberadamente <strong>não</strong> anotado com {@code @JsonCreator}:
     * a desserialização usa o construtor canônico do record, preservando
     * {@code eventId}/{@code occurredAt}/{@code eventType} entre produtor e
     * consumidor (essenciais para rastreabilidade e deduplicação de e-mails).
     */
    public TransferCompletedEvent(
            UUID transferId,
            UUID payerWalletId,
            UUID payeeWalletId,
            BigDecimal amount,
            String description,
            String payerDocument,
            String payeeDocument,
            String payerEmail,
            String payeeEmail,
            Instant completedAt,
            String correlationId) {
        this(UUID.randomUUID(), Instant.now(), correlationId, "TransferCompletedEvent",
                transferId, payerWalletId, payeeWalletId, amount, description,
                payerDocument, payeeDocument, payerEmail, payeeEmail, completedAt);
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
