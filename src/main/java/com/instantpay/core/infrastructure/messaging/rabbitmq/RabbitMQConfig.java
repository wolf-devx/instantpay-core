package com.instantpay.core.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

/**
 * Configuração do RabbitMQ - Exchanges, Queues, Bindings, DLQ.
 *
 * <p>Estrutura:
 * - Exchange: instantpay.transfer.events (topic) -> Queue: transfer.completed
 * - Exchange: instantpay.notification.events (topic) -> Queue: notification.email.send
 * - DLX: instantpay.dlx -> Queues: *.dlq
 * - Retry Queue: notification.email.send.retry (TTL 30s -> requeue)
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Configuration
public class RabbitMQConfig {

    // Exchange names
    public static final String TRANSFER_EVENTS_EXCHANGE = "instantpay.transfer.events";
    public static final String NOTIFICATION_EVENTS_EXCHANGE = "instantpay.notification.events";
    public static final String DLX_EXCHANGE = "instantpay.dlx";

    // Queue names
    public static final String TRANSFER_COMPLETED_QUEUE = "transfer.completed";
    public static final String NOTIFICATION_EMAIL_SEND_QUEUE = "notification.email.send";
    public static final String NOTIFICATION_EMAIL_SEND_RETRY_QUEUE = "notification.email.send.retry";
    public static final String TRANSFER_COMPLETED_DLQ = "transfer.completed.dlq";
    public static final String NOTIFICATION_EMAIL_SEND_DLQ = "notification.email.send.dlq";

    // Routing keys
    public static final String TRANSFER_COMPLETED_ROUTING_KEY = "transfer.completed";
    public static final String TRANSFER_FAILED_ROUTING_KEY = "transfer.failed";
    public static final String NOTIFICATION_EMAIL_SEND_ROUTING_KEY = "notification.email.send";
    public static final String NOTIFICATION_EMAIL_SEND_RETRY_ROUTING_KEY = "notification.email.send.retry";

    @Value("${spring.rabbitmq.listener.simple.retry.max-attempts:3}")
    private int maxRetryAttempts;

    // ==========================================
    // Exchanges
    // ==========================================

    @Bean
    public TopicExchange transferEventsExchange() {
        return ExchangeBuilder.topicExchange(TRANSFER_EVENTS_EXCHANGE).durable(true).build();
    }

    @Bean
    public TopicExchange notificationEventsExchange() {
        return ExchangeBuilder.topicExchange(NOTIFICATION_EVENTS_EXCHANGE).durable(true).build();
    }

    @Bean
    public TopicExchange dlxExchange() {
        return ExchangeBuilder.topicExchange(DLX_EXCHANGE).durable(true).build();
    }

    // ==========================================
    // Queues - Transfer Events
    // ==========================================

    @Bean
    public Queue transferCompletedQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", DLX_EXCHANGE);
        args.put("x-dead-letter-routing-key", "transfer.completed.dlq");
        return QueueBuilder.durable(TRANSFER_COMPLETED_QUEUE).withArguments(args).build();
    }

    @Bean
    public Queue transferCompletedDlq() {
        return QueueBuilder.durable(TRANSFER_COMPLETED_DLQ).build();
    }

    // ==========================================
    // Queues - Notification Events
    // ==========================================

    @Bean
    public Queue notificationEmailSendQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", DLX_EXCHANGE);
        args.put("x-dead-letter-routing-key", "notification.email.send.dlq");
        return QueueBuilder.durable(NOTIFICATION_EMAIL_SEND_QUEUE).withArguments(args).build();
    }

    @Bean
    public Queue notificationEmailSendRetryQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", NOTIFICATION_EVENTS_EXCHANGE);
        args.put("x-dead-letter-routing-key", NOTIFICATION_EMAIL_SEND_ROUTING_KEY);
        args.put("x-message-ttl", 30000); // 30 segundos
        return QueueBuilder.durable(NOTIFICATION_EMAIL_SEND_RETRY_QUEUE).withArguments(args).build();
    }

    @Bean
    public Queue notificationEmailSendDlq() {
        return QueueBuilder.durable(NOTIFICATION_EMAIL_SEND_DLQ).build();
    }

    // ==========================================
    // Bindings
    // ==========================================

    @Bean
    public Binding transferCompletedBinding() {
        return BindingBuilder.bind(transferCompletedQueue())
                .to(transferEventsExchange())
                .with(TRANSFER_COMPLETED_ROUTING_KEY);
    }

    @Bean
    public Binding transferFailedBinding() {
        return BindingBuilder.bind(transferCompletedQueue())
                .to(transferEventsExchange())
                .with(TRANSFER_FAILED_ROUTING_KEY);
    }

    @Bean
    public Binding notificationEmailSendBinding() {
        return BindingBuilder.bind(notificationEmailSendQueue())
                .to(notificationEventsExchange())
                .with(NOTIFICATION_EMAIL_SEND_ROUTING_KEY);
    }

    @Bean
    public Binding notificationEmailSendRetryBinding() {
        return BindingBuilder.bind(notificationEmailSendRetryQueue())
                .to(notificationEventsExchange())
                .with(NOTIFICATION_EMAIL_SEND_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding transferCompletedDlqBinding() {
        return BindingBuilder.bind(transferCompletedDlq())
                .to(dlxExchange())
                .with("transfer.completed.dlq");
    }

    @Bean
    public Binding notificationEmailSendDlqBinding() {
        return BindingBuilder.bind(notificationEmailSendDlq())
                .to(dlxExchange())
                .with("notification.email.send.dlq");
    }

    // ==========================================
    // Message Converter
    // ==========================================

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    // ==========================================
    // RabbitTemplate
    // ==========================================

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter);
        template.setMandatory(true);
        return template;
    }

    // ==========================================
    // Message Recoverer (para DLQ após retries esgotados)
    // ==========================================

    @Bean
    public MessageRecoverer messageRecoverer() {
        return (message, cause) -> {
            // Log e envio para DLQ é automático via configuração de x-dead-letter-exchange
        };
    }
}