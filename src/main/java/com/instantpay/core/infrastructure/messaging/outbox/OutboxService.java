package com.instantpay.core.infrastructure.messaging.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.instantpay.core.application.port.out.OutboxPort;
import com.instantpay.core.domain.event.DomainEvent;
import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.domain.repository.OutboxRepository;
import com.instantpay.core.infrastructure.messaging.rabbitmq.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Serviço que grava eventos de domínio na outbox transacional.
 *
 * <p>A gravação acontece dentro da transação de negócio: ou a mudança de negócio
 * e o evento são commitados juntos, ou nenhum dos dois. A publicação no broker
 * é feita depois, pelo {@link OutboxPublisher}, que só enxerga linhas commitadas.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxService implements OutboxPort {

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(DomainEvent event, Destination destination) {
        DestinationSpec spec = DestinationSpec.of(destination);

        OutboxEvent outboxEvent = new OutboxEvent(
                UUID.randomUUID(),
                event.getClass().getName(),
                spec.exchange(),
                spec.routingKey(),
                serialize(event),
                Instant.now()
        );

        outboxRepository.save(outboxEvent);
        log.debug("Event queued in outbox: type={} exchange={} routingKey={} id={}",
                event.getClass().getSimpleName(), spec.exchange(), spec.routingKey(), outboxEvent.getId());
    }

    private String serialize(DomainEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao serializar evento para a outbox: "
                    + event.getClass().getName(), e);
        }
    }

    /**
     * Destino (exchange + routing key) de cada tipo de evento suportado.
     */
    public record DestinationSpec(String exchange, String routingKey) {

        public static DestinationSpec of(Destination destination) {
            return switch (destination) {
                case TRANSFER_COMPLETED -> new DestinationSpec(
                        RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE,
                        RabbitMQConfig.TRANSFER_COMPLETED_ROUTING_KEY);
                case TRANSFER_FAILED -> new DestinationSpec(
                        RabbitMQConfig.TRANSFER_EVENTS_EXCHANGE,
                        RabbitMQConfig.TRANSFER_FAILED_ROUTING_KEY);
                case USER_CREATED -> new DestinationSpec(
                        RabbitMQConfig.NOTIFICATION_EVENTS_EXCHANGE,
                        RabbitMQConfig.NOTIFICATION_EMAIL_SEND_ROUTING_KEY);
            };
        }
    }
}
