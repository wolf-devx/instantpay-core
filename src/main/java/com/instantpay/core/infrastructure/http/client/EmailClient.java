package com.instantpay.core.infrastructure.http.client;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Cliente para envio de e-mails via JavaMailSender (MailHog).
 *
 * <p>O envio é <strong>síncrono</strong> de propósito: o consumer RabbitMQ já roda
 * em threads próprias e precisa receber a exceção para acionar retry e DLQ.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class EmailClient {

    private static final Logger log = LoggerFactory.getLogger(EmailClient.class);

    private final JavaMailSender mailSender;

    @Value("${app.email.from:noreply@instantpay.local}")
    private String from;

    /**
     * Envia e-mail em texto puro. Falhas são propagadas como {@link MailException}
     * para que o listener RabbitMQ aplique a política de retry/DLQ.
     */
    public void sendEmail(String to, String subject, String body) {
        if (!StringUtils.hasText(to)) {
            throw new IllegalArgumentException("Recipient email is required");
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to.trim());
            helper.setSubject(subject);
            helper.setText(body, false);

            mailSender.send(message);
            log.info("Email sent to: {} with subject: {}", to, subject);
        } catch (MessagingException e) {
            log.error("Failed to send email to: {} - {}", to, e.getMessage(), e);
            throw new MailSendException("Failed to send email to " + to, e);
        } catch (MailException e) {
            log.error("Mail server error sending email to: {} - {}", to, e.getMessage(), e);
            throw e;
        }
    }
}
