package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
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

    @JsonCreator
    public UserCreatedEvent(
            @JsonProperty("userId") UUID userId,
            @JsonProperty("document") String document,
            @JsonProperty("email") String email,
            @JsonProperty("fullName") String fullName,
            @JsonProperty("type") UserType type,
            @JsonProperty("walletId") UUID walletId,
            @JsonProperty("correlationId") String correlationId) {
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

    @Override
    @JsonIgnore
    public Object getPayload() {
        return this;
    }
}