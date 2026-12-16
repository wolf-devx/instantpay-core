package com.instantpay.core.infrastructure.messaging.event;

import com.instantpay.core.application.port.out.EventPublisherPort;
import com.instantpay.core.domain.event.DomainEvent;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.infrastructure.messaging.rabbitmq.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Implementação do EventPublisherPort usando RabbitMQ.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class EventPublisherImpl implements EventPublisherPort {

    private static final Logger log = LoggerFactory.getLogger(EventPublisherImpl.class);

    private final RabbitTemplate rabbitTemplate;

    @Override
    public void publish(DomainEvent event, String routingKey) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE, routingKey, event);
            log.debug("Published event: {} with routingKey: {}", event.getEventType(), routingKey);
        } catch (Exception e) {
            log.error("Failed to publish event: {} - {}", event.getEventType(), e.getMessage(), e);
            throw new RuntimeException("Failed to publish event", e);
        }
    }

    @Override
    public void publishTransferCompleted(TransferCompletedEvent event) {
        publish(event, RabbitMQConfig.TRANSFER_COMPLETED_ROUTING_KEY);
    }

    @Override
    public void publishTransferFailed(TransferFailedEvent event) {
        publish(event, RabbitMQConfig.TRANSFER_FAILED_ROUTING_KEY);
    }

    @Override
    public void publishUserCreated(UserCreatedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.NOTIFICATION_EVENTS_EXCHANGE,
                    RabbitMQConfig.NOTIFICATION_EMAIL_SEND_ROUTING_KEY, event);
            log.debug("Published UserCreatedEvent for user: {}", event.userId());
        } catch (Exception e) {
            log.error("Failed to publish UserCreatedEvent: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to publish UserCreatedEvent", e);
        }
    }
}