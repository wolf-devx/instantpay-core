package com.instantpay.core.domain.model;

/**
 * Status de um evento na outbox transacional.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public enum OutboxStatus {

    /**
     * Aguardando publicação no broker.
     */
    PENDING,

    /**
     * Reservado por um poller para publicação (evita publicação concorrente).
     */
    PROCESSING,

    /**
     * Publicado com sucesso no broker.
     */
    PUBLISHED,

    /**
     * Esgotou as tentativas de publicação; exige intervenção/inspeção.
     */
    FAILED
}
