package com.instantpay.core.domain.model;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento de domínio persistido na outbox transacional.
 *
 * <p>A outbox garante que o evento seja gravado na <strong>mesma transação</strong>
 * da mudança de negócio e publicado no broker apenas depois do commit, eliminando
 * a janela de perda entre "commit do banco" e "publicação no broker".
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Getter
@Setter
@ToString(onlyExplicitlyIncluded = true)
public class OutboxEvent {

    @ToString.Include
    private UUID id;

    /**
     * Classe completa do evento (ex.: com.instantpay.core.domain.event.TransferCompletedEvent).
     */
    @ToString.Include
    private String eventType;

    /**
     * Exchange de destino no broker.
     */
    @ToString.Include
    private String exchange;

    /**
     * Routing key de destino.
     */
    @ToString.Include
    private String routingKey;

    /**
     * Evento serializado em JSON.
     */
    private String payload;

    private OutboxStatus status = OutboxStatus.PENDING;

    private int attempts;

    private String lastError;

    private Instant createdAt;

    /**
     * Momento a partir do qual o evento pode ser publicado (backoff e visibilidade).
     */
    private Instant nextAttemptAt;

    private Instant publishedAt;

    public OutboxEvent() {
    }

    public OutboxEvent(UUID id, String eventType, String exchange, String routingKey,
                       String payload, Instant createdAt) {
        this.id = id;
        this.eventType = eventType;
        this.exchange = exchange;
        this.routingKey = routingKey;
        this.payload = payload;
        this.status = OutboxStatus.PENDING;
        this.attempts = 0;
        this.createdAt = createdAt;
        this.nextAttemptAt = createdAt;
    }
}
