package com.instantpay.core.domain.event;

import com.instantpay.core.domain.model.UserType;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento disparado quando um novo usuário é criado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record UserCreatedEvent(
        UUID eventId,
        Instant occurredAt,
        String correlationId,
        String eventType,

        // Payload
        UUID userId,
        String document,
        String email,
        String fullName,
        UserType type,
        UUID walletId
) implements DomainEvent {

    /**
     * Construtor de conveniência: gera a identidade do evento.
     *
     * <p>Deliberadamente <strong>não</strong> anotado com {@code @JsonCreator}:
     * a desserialização usa o construtor canônico do record, preservando
     * {@code eventId}/{@code occurredAt}/{@code eventType} entre produtor e
     * consumidor (essenciais para rastreabilidade e deduplicação de e-mails).
     */
    public UserCreatedEvent(
            UUID userId,
            String document,
            String email,
            String fullName,
            UserType type,
            UUID walletId,
            String correlationId) {
        this(UUID.randomUUID(), Instant.now(), correlationId, "UserCreatedEvent",
                userId, document, email, fullName, type, walletId);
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