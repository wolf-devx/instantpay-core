package com.instantpay.core.infrastructure.messaging.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.instantpay.core.application.port.out.EventPublisherPort;
import com.instantpay.core.domain.event.DomainEvent;
import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.domain.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Poller da outbox transacional: publica no broker os eventos commitados.
 *
 * <p>Fluxo a cada ciclo:
 * <ol>
 *   <li>Reserva (claim) uma lote de eventos prontos, impedindo publicação concorrente</li>
 *   <li>Publica cada evento no exchange/routing key registrados</li>
 *   <li>Em sucesso: marca como PUBLISHED</li>
 *   <li>Em falha: reagenda com backoff exponencial; ao esgotar as tentativas, marca como FAILED</li>
 * </ol>
 *
 * <p>Como só linhas commitadas são visíveis, a publicação sempre ocorre
 * <strong>após</strong> o commit da transação de negócio. Se o broker estiver
 * fora, o evento permanece na outbox e será publicado quando o broker voltar.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisher {

    private static final String TRUSTED_EVENT_PACKAGE = "com.instantpay.core.domain.event";

    private final OutboxRepository outboxRepository;
    private final EventPublisherPort eventPublisher;
    private final ObjectMapper objectMapper;

    @Value("${app.outbox.enabled:true}")
    private boolean enabled;

    @Value("${app.outbox.batch-size:50}")
    private int batchSize;

    @Value("${app.outbox.max-attempts:10}")
    private int maxAttempts;

    @Value("${app.outbox.backoff-initial-ms:1000}")
    private long backoffInitialMs;

    @Value("${app.outbox.backoff-max-ms:60000}")
    private long backoffMaxMs;

    @Value("${app.outbox.lock-timeout-ms:60000}")
    private long lockTimeoutMs;

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    public void publishPendingEvents() {
        if (!enabled) {
            return;
        }

        Instant now = Instant.now();
        List<OutboxEvent> claimed;
        try {
            claimed = outboxRepository.claimPending(now, batchSize, now.plusMillis(lockTimeoutMs));
        } catch (Exception e) {
            log.error("Failed to claim pending outbox events", e);
            return;
        }

        if (claimed.isEmpty()) {
            return;
        }

        log.debug("Publishing {} outbox event(s)", claimed.size());
        for (OutboxEvent event : claimed) {
            publish(event);
        }
    }

    private void publish(OutboxEvent event) {
        try {
            DomainEvent domainEvent = deserialize(event);
            eventPublisher.publish(event.getExchange(), domainEvent, event.getRoutingKey());
            outboxRepository.markPublished(event.getId(), Instant.now());
            log.info("Outbox event published: type={} exchange={} routingKey={} id={}",
                    event.getEventType(), event.getExchange(), event.getRoutingKey(), event.getId());
        } catch (Exception e) {
            handleFailure(event, e);
        }
    }

    private void handleFailure(OutboxEvent event, Exception error) {
        String message = error.getClass().getSimpleName() + ": " + error.getMessage();

        if (event.getAttempts() >= maxAttempts) {
            outboxRepository.markFailed(event.getId(), message);
            log.error("Outbox event exhausted retries and was marked as FAILED: type={} id={} attempts={}",
                    event.getEventType(), event.getId(), event.getAttempts(), error);
            return;
        }

        Instant nextAttempt = Instant.now().plus(backoff(event.getAttempts()));
        outboxRepository.markRetry(event.getId(), message, nextAttempt);
        log.warn("Failed to publish outbox event, retry scheduled: type={} id={} attempts={} nextAttempt={}",
                event.getEventType(), event.getId(), event.getAttempts(), nextAttempt, error);
    }

    /**
     * Backoff exponencial limitado pelo máximo configurado.
     */
    private Duration backoff(int attempts) {
        long delay = backoffInitialMs * (long) Math.pow(2, Math.max(0, attempts - 1));
        return Duration.ofMillis(Math.min(delay, backoffMaxMs));
    }

    private DomainEvent deserialize(OutboxEvent event) throws Exception {
        String eventType = event.getEventType();
        if (eventType == null || !eventType.startsWith(TRUSTED_EVENT_PACKAGE)) {
            throw new IllegalStateException("Tipo de evento não permitido na outbox: " + eventType);
        }

        Class<?> type = Class.forName(eventType);
        if (!DomainEvent.class.isAssignableFrom(type)) {
            throw new IllegalStateException("Tipo de evento inválido na outbox: " + eventType);
        }

        return objectMapper.readValue(event.getPayload(), type.asSubclass(DomainEvent.class));
    }
}
