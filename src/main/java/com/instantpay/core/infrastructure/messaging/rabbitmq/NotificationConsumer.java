package com.instantpay.core.infrastructure.messaging.rabbitmq;

import com.instantpay.core.domain.event.DomainEvent;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.infrastructure.http.client.EmailClient;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Consumer de eventos de notificação (RabbitMQ).
 *
 * <p>Processa eventos de transferência completada/falhou e usuário criado
 * para envio de e-mails via MailHog.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class NotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationConsumer.class);

    private final EmailClient emailClient;

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_EMAIL_SEND_QUEUE)
    public void handleNotification(@Payload DomainEvent event,
                                   @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
                                   @Header(AmqpHeaders.MESSAGE_ID) String messageId) {
        log.info("Received notification event: {} (messageId: {})", event.getEventType(), messageId);

        try {
            switch (event) {
                case TransferCompletedEvent e -> handleTransferCompleted(e);
                case TransferFailedEvent e -> handleTransferFailed(e);
                case UserCreatedEvent e -> handleUserCreated(e);
                default -> log.warn("Unknown event type: {}", event.getEventType());
            }
        } catch (Exception e) {
            log.error("Error processing notification event: {}", e.getMessage(), e);
            // Re-throw para retry/DLQ
            throw e;
        }
    }

    private void handleTransferCompleted(TransferCompletedEvent event) {
        String subject = "Transferência Realizada com Sucesso - InstantPay";
        String body = buildTransferCompletedEmail(event);

        emailClient.sendEmail(
                maskDocument(event.payerDocument()),
                subject,
                body
        );

        emailClient.sendEmail(
                maskDocument(event.payeeDocument()),
                subject.replace("Realizada", "Recebida"),
                body.replace("enviou", "recebeu")
        );

        log.info("Transfer completed emails sent for transfer: {}", event.transferId());
    }

    private void handleTransferFailed(TransferFailedEvent event) {
        String subject = "Transferência Falhou - InstantPay";
        String body = buildTransferFailedEmail(event);

        emailClient.sendEmail(
                maskDocument(event.payerDocument()),
                subject,
                body
        );

        log.info("Transfer failed email sent for transfer: {}", event.transferId());
    }

    private void handleUserCreated(UserCreatedEvent event) {
        String subject = "Bem-vindo ao InstantPay!";
        String body = buildWelcomeEmail(event);

        emailClient.sendEmail(event.email(), subject, body);

        log.info("Welcome email sent for user: {}", event.userId());
    }

    private String buildTransferCompletedEmail(TransferCompletedEvent event) {
        return String.format("""
                Olá,
                
                Sua transferência foi processada com sucesso!
                
                Detalhes:
                - ID da Transferência: %s
                - Valor: R$ %.2f
                - Descrição: %s
                - Data/Hora: %s
                - Pagador: %s
                - Recebedor: %s
                
                Obrigado por usar o InstantPay!
                
                --
                InstantPay Core
                """,
                event.transferId(),
                event.amount(),
                event.description() != null ? event.description() : "Sem descrição",
                event.completedAt(),
                maskDocument(event.payerDocument()),
                maskDocument(event.payeeDocument())
        );
    }

    private String buildTransferFailedEmail(TransferFailedEvent event) {
        return String.format("""
                Olá,
                
                Infelizmente sua transferência não pôde ser processada.
                
                Detalhes:
                - ID da Transferência: %s
                - Valor: R$ %.2f
                - Descrição: %s
                - Motivo: %s
                - Data/Hora: %s
                
                Por favor, tente novamente ou entre em contato com o suporte.
                
                --
                InstantPay Core
                """,
                event.transferId(),
                event.amount(),
                event.description() != null ? event.description() : "Sem descrição",
                event.failureReason(),
                event.failedAt()
        );
    }

    private String buildWelcomeEmail(UserCreatedEvent event) {
        return String.format("""
                Olá %s,
                
                Bem-vindo ao InstantPay! Sua conta foi criada com sucesso.
                
                Detalhes da sua conta:
                - Tipo: %s
                - Documento: %s
                - E-mail: %s
                - ID da Carteira: %s
                
                Sua carteira digital está pronta para uso. Comece a fazer transferências instantâneas agora mesmo!
                
                --
                InstantPay Core
                """,
                event.fullName(),
                event.type().getDescription(),
                maskDocument(event.document()),
                event.email(),
                event.walletId()
        );
    }

    private String maskDocument(String document) {
        if (document == null) return "***";
        if (document.length() == 11) {
            // CPF: 123.456.789-XX
            return String.format("%s.***.%s-%s",
                    document.substring(0, 3),
                    document.substring(6, 9),
                    document.substring(9));
        } else if (document.length() == 14) {
            // CNPJ: 12.345.678/XXXX-XX
            return String.format("%s.%s.%s/****-%s",
                    document.substring(0, 2),
                    document.substring(2, 5),
                    document.substring(5, 8),
                    document.substring(12));
        }
        return "***";
    }
}