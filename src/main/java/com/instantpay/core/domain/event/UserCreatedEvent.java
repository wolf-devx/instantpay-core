package com.instantpay.core.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.UserType;
import lombok.Value;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento disparado quando um novo usuário é criado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class UserCreatedEvent implements DomainEvent {

    UUID eventId;
    Instant occurredAt;
    String correlationId;
    String eventType;

    // Payload
    UUID userId;
    String document;
    String email;
    String fullName;
    UserType type;
    UUID walletId;

    @JsonCreator
    public UserCreatedEvent(
            @JsonProperty("userId") UUID userId,
            @JsonProperty("document") String document,
            @JsonProperty("email") String email,
            @JsonProperty("fullName") String fullName,
            @JsonProperty("type") UserType type,
            @JsonProperty("walletId") UUID walletId,
            @JsonProperty("correlationId") String correlationId) {
        this.eventId = UUID.randomUUID();
        this.occurredAt = Instant.now();
        this.correlationId = correlationId;
        this.eventType = "UserCreatedEvent";
        this.userId = userId;
        this.document = document;
        this.email = email;
        this.fullName = fullName;
        this.type = type;
        this.walletId = walletId;
    }

    @Override
    public Object getPayload() {
        return this;
    }
}