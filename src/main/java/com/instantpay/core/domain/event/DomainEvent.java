package com.instantpay.core.domain.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Interface base para eventos de domínio.
 *
 * <p>Todos os eventos de domínio devem implementar esta interface para garantir
 * rastreabilidade via Correlation ID e timestamp.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface DomainEvent {

    /**
     * Identificador único do evento.
     */
    UUID getEventId();

    /**
     * Timestamp de quando o evento ocorreu.
     */
    Instant getOccurredAt();

    /**
     * Correlation ID para rastreamento distribuído.
     */
    String getCorrelationId();

    /**
     * Tipo do evento (nome da classe simplificado).
     */
    String getEventType();

    /**
     * Payload do evento para serialização.
     */
    Object getPayload();
}