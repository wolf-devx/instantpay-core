package com.instantpay.core.infrastructure.messaging.rabbitmq;

import com.instantpay.core.domain.event.DomainEvent;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.infrastructure.cache.NotificationDeduplicationService;
import com.instantpay.core.infrastructure.http.client.EmailClient;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.UUID;

/**
 * Consumer de eventos de notificação (RabbitMQ).
 *
 * <p>Processa eventos de transferência completada/falhou e usuário criado
 * para envio de e-mails via MailHog.
 *
 * <p>Os eventos de transferência chegam pela fila {@code transfer.completed}
 * (exchange {@code instantpay.transfer.events}) e os de usuário pela fila
 * {@code notification.email.send} (exchange {@code instantpay.notification.events}).
 * Em ambos os casos as falhas de envio são propagadas para o listener container,
 * acionando o retry com backoff e, ao esgotar, a DLQ configurada na fila.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class NotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationConsumer.class);

    private final EmailClient emailClient;
    private final NotificationDeduplicationService deduplicationService;

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_EMAIL_SEND_QUEUE)
    public void handleNotification(@Payload DomainEvent event,
                                   @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
                                   @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        process(event, messageId);
    }

    @RabbitListener(queues = RabbitMQConfig.TRANSFER_COMPLETED_QUEUE)
    public void handleTransferEvent(@Payload DomainEvent event,
                                    @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
                                    @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        process(event, messageId);
    }

    private void process(DomainEvent event, String messageId) {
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
        String dedupKey = deduplicationKey(event);

        sendToRecipient(dedupKey, event.payerEmail(), subject, body,
                "pagador", event.transferId());

        sendToRecipient(
                dedupKey,
                event.payeeEmail(),
                subject.replace("Realizada", "Recebida"),
                body.replace("enviou", "recebeu"),
                "recebedor",
                event.transferId()
        );

        log.info("Transfer completed emails processed for transfer: {}", event.transferId());
    }

    private void handleTransferFailed(TransferFailedEvent event) {
        String subject = "Transferência Falhou - InstantPay";
        String body = buildTransferFailedEmail(event);

        sendToRecipient(deduplicationKey(event), event.payerEmail(), subject, body,
                "pagador", event.transferId());

        log.info("Transfer failed email processed for transfer: {}", event.transferId());
    }

    private void handleUserCreated(UserCreatedEvent event) {
        String subject = "Bem-vindo ao InstantPay!";
        String body = buildWelcomeEmail(event);

        sendToRecipient(deduplicationKey(event), event.email(), subject, body,
                "usuário", event.userId());

        log.info("Welcome email processed for user: {}", event.userId());
    }

    /**
     * Chave estável de deduplicação do envio.
     *
     * <p>Usa o {@code correlationId} (identificador do evento gerado na origem e
     * preservado na serialização); quando ausente, recorre ao {@code eventId}.
     */
    private String deduplicationKey(DomainEvent event) {
        if (event.getCorrelationId() != null && !event.getCorrelationId().isBlank()) {
            return event.getCorrelationId();
        }
        return event.getEventId() != null ? event.getEventId().toString() : "unknown-event";
    }

    /**
     * Envia o e-mail usando o endereço real do destinatário.
     *
     * <p>Regras:
     * <ul>
     *   <li>Sem e-mail no evento: ignora com log (documentos mascarados nunca
     *       são usados como destinatário)</li>
     *   <li>E-mail já enviado para o mesmo evento/destinatário: ignora
     *       (a entrega do broker é at-least-once e poderia duplicar o e-mail)</li>
     *   <li>Falha no envio: libera a reserva e propaga a exceção para o
     *       retry/DLQ do listener</li>
     * </ul>
     */
    private void sendToRecipient(String dedupKey, String recipientEmail, String subject, String body,
                                 String role, UUID referenceId) {
        if (!StringUtils.hasText(recipientEmail)) {
            log.warn("Skipping {} email for reference {}: recipient email is missing in event", role, referenceId);
            return;
        }

        String reservationToken;
        try {
            reservationToken = deduplicationService.tryReserve(dedupKey, recipientEmail);
        } catch (Exception e) {
            // Dedup indisponível: enviar mesmo assim (notificação é best-effort).
            log.warn("Notification deduplication check failed, sending email anyway: event={} recipient={}",
                    dedupKey, recipientEmail, e);
            emailClient.sendEmail(recipientEmail, subject, body);
            return;
        }

        if (reservationToken == null) {
            // E-mail já enviado para este evento/destinatário.
            return;
        }

        try {
            emailClient.sendEmail(recipientEmail, subject, body);
        } catch (Exception e) {
            // Liberar a reserva para permitir reenvio na próxima tentativa.
            deduplicationService.release(dedupKey, recipientEmail, reservationToken);
            throw e;
        }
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
