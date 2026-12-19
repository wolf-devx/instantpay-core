package com.instantpay.core.infrastructure.messaging.event;

import com.instantpay.core.application.port.out.EventPublisherPort;
import com.instantpay.core.domain.event.DomainEvent;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Implementação do EventPublisherPort usando RabbitMQ.
 *
 * <p>Quando o broker suporta <em>publisher confirms</em>, a publicação só
 * retorna com sucesso após o <em>ack</em> do broker. Mensagens não roteadas
 * (sem binding) e <em>nacks</em> geram exceção, permitindo que a outbox
 * transacional reagende o evento em vez de marcá-lo como publicado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class EventPublisherImpl implements EventPublisherPort {

    private static final Logger log = LoggerFactory.getLogger(EventPublisherImpl.class);

    private final RabbitTemplate rabbitTemplate;
    private final ConnectionFactory connectionFactory;

    @Value("${app.rabbitmq.publisher-confirm-timeout-ms:5000}")
    private long confirmTimeoutMs;

    @Override
    public void publish(String exchange, DomainEvent event, String routingKey) {
        try {
            if (publisherConfirmsEnabled()) {
                publishWithConfirm(exchange, event, routingKey);
            } else {
                rabbitTemplate.convertAndSend(exchange, routingKey, event);
            }
            log.debug("Published event: {} with routingKey: {}", event.getEventType(), routingKey);
        } catch (Exception e) {
            log.error("Failed to publish event: {} - {}", event.getEventType(), e.getMessage(), e);
            throw new RuntimeException("Failed to publish event", e);
        }
    }

    /**
     * Publica aguardando o confirmação do broker.
     */
    private void publishWithConfirm(String exchange, DomainEvent event, String routingKey) throws Exception {
        CorrelationData correlationData = new CorrelationData(UUID.randomUUID().toString());
        rabbitTemplate.convertAndSend(exchange, routingKey, event, correlationData);

        CorrelationData.Confirm confirm = correlationData.getFuture()
                .get(confirmTimeoutMs, TimeUnit.MILLISECONDS);

        if (!confirm.isAck()) {
            throw new AmqpException("Broker não confirmou a publicação (nack): " + confirm.getReason());
        }
        if (correlationData.getReturned() != null) {
            throw new AmqpException("Mensagem não roteada (exchange sem binding): "
                    + correlationData.getReturned().getReplyText());
        }
    }

    private boolean publisherConfirmsEnabled() {
        return connectionFactory instanceof CachingConnectionFactory cachingConnectionFactory
                && cachingConnectionFactory.isPublisherConfirms();
    }
}
