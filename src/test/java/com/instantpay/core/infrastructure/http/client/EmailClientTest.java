package com.instantpay.core.infrastructure.http.client;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes do {@link EmailClient}.
 *
 * <p>Cobre o item 10: o envio é síncrono e as falhas são propagadas para que o
 * listener do RabbitMQ acione o retry e, ao esgotar, a DLQ.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EmailClient - Envio de E-mail")
class EmailClientTest {

    @Mock
    private JavaMailSender mailSender;

    private EmailClient emailClient;

    @BeforeEach
    void setUp() {
        emailClient = new EmailClient(mailSender);
        ReflectionTestUtils.setField(emailClient, "from", "noreply@instantpay.local");
    }

    @Test
    @DisplayName("Deve enviar o e-mail para o destinatário informado")
    void shouldSendEmailToRecipient() throws Exception {
        // Given
        MimeMessage message = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(message);

        // When
        emailClient.sendEmail("joao@email.com", "Assunto", "Corpo do e-mail");

        // Then
        verify(mailSender).send(message);
        assertThat(message.getAllRecipients()).hasSize(1);
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("joao@email.com");
        assertThat(message.getSubject()).isEqualTo("Assunto");
    }

    @Test
    @DisplayName("Deve propagar falha do servidor de e-mail para o retry do listener")
    void shouldPropagateMailFailure() {
        // Given
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("SMTP indisponível")).when(mailSender).send(any(MimeMessage.class));

        // When & Then
        assertThatThrownBy(() -> emailClient.sendEmail("joao@email.com", "Assunto", "Corpo"))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("SMTP indisponível");
    }

    @Test
    @DisplayName("Deve rejeitar destinatário vazio sem chamar o servidor de e-mail")
    void shouldRejectEmptyRecipient() {
        // When & Then
        assertThatThrownBy(() -> emailClient.sendEmail("   ", "Assunto", "Corpo"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Recipient email is required");

        verify(mailSender, never()).send(any(MimeMessage.class));
    }
}
