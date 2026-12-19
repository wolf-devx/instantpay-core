package com.instantpay.core.infrastructure.messaging.rabbitmq;

import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.infrastructure.cache.NotificationDeduplicationService;
import com.instantpay.core.infrastructure.http.client.EmailClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mail.MailSendException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes do {@link NotificationConsumer}.
 *
 * <p>Cobre os itens 9 (destinatários corretos) e 10 (propagação de erros para
 * retry/DLQ):
 * <ul>
 *   <li>O e-mail é enviado para o endereço real do pagador/recebedor</li>
 *   <li>Documentos mascarados aparecem apenas no corpo, nunca como destinatário</li>
 *   <li>Evento legado sem e-mail é ignorado (sem envio)</li>
 *   <li>Falha do cliente de e-mail é propagada para o listener container</li>
 *   <li>E-mail duplicado (entrega at-least-once) não é reenviado</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("NotificationConsumer - Notificações")
class NotificationConsumerTest {

    private static final UUID TRANSFER_ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID PAYER_WALLET_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PAYEE_WALLET_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String RESERVATION_TOKEN = "dedup-token-123";

    @Mock
    private EmailClient emailClient;

    @Mock
    private NotificationDeduplicationService deduplicationService;

    private NotificationConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new NotificationConsumer(emailClient, deduplicationService);
        when(deduplicationService.tryReserve(anyString(), anyString())).thenReturn(RESERVATION_TOKEN);
    }

    @Test
    @DisplayName("Deve enviar e-mail de conclusão para os e-mails reais do pagador e recebedor")
    void shouldSendCompletedTransferEmailsToRealRecipients() {
        // Given
        TransferCompletedEvent event = new TransferCompletedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "12345678901",
                "12345678000195",
                "payer@email.com",
                "payee@email.com",
                Instant.now(),
                UUID.randomUUID().toString()
        );

        // When
        consumer.handleTransferEvent(event, 1L, "message-1");

        // Then
        verify(emailClient).sendEmail(eq("payer@email.com"), anyString(), anyString());
        verify(emailClient).sendEmail(eq("payee@email.com"), anyString(), anyString());

        // O documento mascarado pode aparecer no corpo, mas nunca como destinatário
        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailClient, times(2)).sendEmail(anyString(), anyString(), bodyCaptor.capture());
        assertThat(bodyCaptor.getAllValues())
                .allSatisfy(body -> {
                    assertThat(body).contains("123.***.789-01");
                    assertThat(body).contains("12.345.678/****-95");
                    assertThat(body).doesNotContain("12345678901");
                    assertThat(body).doesNotContain("12345678000195");
                });
    }

    @Test
    @DisplayName("Deve enviar e-mail de falha somente para o pagador")
    void shouldSendFailedTransferEmailToPayerOnly() {
        // Given
        TransferFailedEvent event = new TransferFailedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "Motivo da falha",
                "12345678901",
                "12345678000195",
                "payer@email.com",
                "payee@email.com",
                Instant.now(),
                UUID.randomUUID().toString()
        );

        // When
        consumer.handleTransferEvent(event, 2L, "message-2");

        // Then
        verify(emailClient).sendEmail(eq("payer@email.com"), anyString(), anyString());
        verify(emailClient, never()).sendEmail(eq("payee@email.com"), anyString(), anyString());
    }

    @Test
    @DisplayName("Deve ignorar e-mail quando o evento não traz o endereço do destinatário")
    void shouldSkipEmailWhenRecipientIsMissing() {
        // Given - evento legado sem os e-mails dos participantes
        TransferCompletedEvent event = new TransferCompletedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "12345678901",
                "12345678000195",
                null,
                "",
                Instant.now(),
                UUID.randomUUID().toString()
        );

        // When
        consumer.handleTransferEvent(event, 3L, "message-3");

        // Then
        verify(emailClient, never()).sendEmail(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Deve propagar falha de envio para acionar retry/DLQ")
    void shouldPropagateEmailFailure() {
        // Given
        TransferCompletedEvent event = new TransferCompletedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "12345678901",
                "12345678000195",
                "payer@email.com",
                "payee@email.com",
                Instant.now(),
                UUID.randomUUID().toString()
        );
        doThrow(new MailSendException("SMTP indisponível"))
                .when(emailClient).sendEmail(anyString(), anyString(), anyString());

        // When & Then
        assertThatThrownBy(() -> consumer.handleTransferEvent(event, 4L, "message-4"))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("SMTP indisponível");
    }

    @Test
    @DisplayName("Deve enviar e-mail de boas-vindas para o e-mail do usuário")
    void shouldSendWelcomeEmailToUser() {
        // Given
        UserCreatedEvent event = new UserCreatedEvent(
                UUID.randomUUID(),
                "12345678901",
                "joao@email.com",
                "João Silva",
                UserType.COMMON,
                UUID.randomUUID(),
                UUID.randomUUID().toString()
        );

        // When
        consumer.handleNotification(event, 5L, "message-5");

        // Then
        verify(emailClient).sendEmail(eq("joao@email.com"), anyString(), anyString());
    }

    @Test
    @DisplayName("Não deve reenviar e-mail quando o mesmo evento já foi enviado ao destinatário")
    void shouldSkipAlreadySentEmail() {
        // Given - a reserva de deduplicação já existe (e-mail enviado antes)
        when(deduplicationService.tryReserve(anyString(), anyString())).thenReturn(null);

        TransferFailedEvent event = new TransferFailedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "Motivo da falha",
                "12345678901",
                "12345678000195",
                "payer@email.com",
                "payee@email.com",
                Instant.now(),
                UUID.randomUUID().toString()
        );

        // When
        consumer.handleTransferEvent(event, 6L, "message-6");

        // Then
        verify(emailClient, never()).sendEmail(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Deve liberar a reserva de deduplicação quando o envio falha")
    void shouldReleaseDeduplicationReservationOnFailure() {
        // Given
        TransferFailedEvent event = new TransferFailedEvent(
                TRANSFER_ID,
                PAYER_WALLET_ID,
                PAYEE_WALLET_ID,
                new BigDecimal("100.00"),
                "Pagamento",
                "Motivo da falha",
                "12345678901",
                "12345678000195",
                "payer@email.com",
                "payee@email.com",
                Instant.now(),
                UUID.randomUUID().toString()
        );
        doThrow(new MailSendException("SMTP indisponível"))
                .when(emailClient).sendEmail(anyString(), anyString(), anyString());

        // When & Then
        assertThatThrownBy(() -> consumer.handleTransferEvent(event, 7L, "message-7"))
                .isInstanceOf(MailSendException.class);

        verify(deduplicationService).release(anyString(), eq("payer@email.com"), eq(RESERVATION_TOKEN));
    }
}
