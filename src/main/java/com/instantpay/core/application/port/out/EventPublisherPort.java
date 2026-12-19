package com.instantpay.core.application.port.out;

import com.instantpay.core.domain.event.DomainEvent;

/**
 * Porta de Saída para Publicação de Eventos de Domínio.
 *
 * <p>Define o contrato para publicação de eventos no message broker (RabbitMQ).
 * Implementado na camada infrastructure.
 *
 * <p>O destino (exchange + routing key) não é escolhido pelo caso de uso: ele é
 * gravado junto do evento na outbox transacional e reaplicado na publicação.
 * Por isso a única operação exposta recebe explicitamente o destino.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface EventPublisherPort {

    /**
     * Publica um evento de domínio em um exchange/routing key específicos.
     *
     * <p>Usado pelo poller da outbox transacional, que armazena o destino
     * do evento junto com o payload.
     *
     * @param exchange   exchange de destino
     * @param event      evento a ser publicado
     * @param routingKey chave de roteamento
     */
    void publish(String exchange, DomainEvent event, String routingKey);
}
