package com.instantpay.core.application.port.out;

import com.instantpay.core.domain.event.DomainEvent;

/**
 * Porta de Saída para a outbox transacional.
 *
 * <p>Os casos de uso gravam o evento na outbox dentro da transação de negócio;
 * a publicação no broker é feita depois do commit por um poller, garantindo
 * que nenhum evento seja perdido se o broker estiver indisponível.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface OutboxPort {

    /**
     * Destinos de publicação suportados pela outbox.
     */
    enum Destination {
        TRANSFER_COMPLETED,
        TRANSFER_FAILED,
        USER_CREATED
    }

    /**
     * Enfileira o evento na outbox para publicação após o commit.
     *
     * @param event       evento de domínio
     * @param destination destino (exchange + routing key) no broker
     */
    void enqueue(DomainEvent event, Destination destination);
}
