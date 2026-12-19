package com.instantpay.core.infrastructure.messaging.rabbitmq;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Consumer das filas de dead-letter (DLQ).
 *
 * <p>Sem este consumer, as mensagens que esgotaram as tentativas de retry ficam
 * paradas na DLQ, sem qualquer registro além do broker. Aqui cada mensagem é
 * registrada em log (com payload e headers {@code x-death}) e contabilizada em
 * uma métrica Prometheus, permitindo alerta por ausência/presença de mensagens.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@ConditionalOnProperty(name = "app.rabbitmq.dlq-consumer-enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class DeadLetterConsumer {

    private final Counter counter;

    public DeadLetterConsumer(MeterRegistry meterRegistry) {
        this.counter = Counter.builder("instantpay.notifications.dlq.messages")
                .description("Mensagens que esgotaram as tentativas de retry e foram encaminhadas para a DLQ")
                .register(meterRegistry);
    }

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_EMAIL_SEND_DLQ)
    public void handleNotificationDlq(Message message) {
        handle(RabbitMQConfig.NOTIFICATION_EMAIL_SEND_DLQ, message);
    }

    @RabbitListener(queues = RabbitMQConfig.TRANSFER_COMPLETED_DLQ)
    public void handleTransferDlq(Message message) {
        handle(RabbitMQConfig.TRANSFER_COMPLETED_DLQ, message);
    }

    private void handle(String queue, Message message) {
        counter.increment();

        String body = message.getBody() != null ? new String(message.getBody(), StandardCharsets.UTF_8) : "";
        log.error("Dead-lettered message received: queue={} routingKey={} messageId={} deathInfo={} payload={}",
                queue,
                message.getMessageProperties().getReceivedRoutingKey(),
                message.getMessageProperties().getMessageId(),
                message.getMessageProperties().getHeaders().get("x-death"),
                body);
    }
}
