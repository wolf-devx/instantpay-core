package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Interface do repositório da outbox transacional (Porta de Saída - Domain).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface OutboxRepository {

    /**
     * Persiste um evento na outbox (participa da transação corrente).
     */
    OutboxEvent save(OutboxEvent event);

    /**
     * Reserva (claim) eventos prontos para publicação, evitando publicação
     * concorrente do mesmo evento por mais de um poller.
     *
     * @param now             instante de referência
     * @param limit           quantidade máxima de eventos
     * @param visibilityUntil instante até o qual o evento fica reservado
     * @return eventos reservados (status PROCESSING)
     */
    List<OutboxEvent> claimPending(Instant now, int limit, Instant visibilityUntil);

    /**
     * Marca o evento como publicado com sucesso.
     */
    void markPublished(UUID id, Instant publishedAt);

    /**
     * Marca a tentativa como falhada, reagendando a próxima tentativa.
     */
    void markRetry(UUID id, String error, Instant nextAttemptAt);

    /**
     * Marca o evento como definitivamente falhado (esgotou as tentativas).
     */
    void markFailed(UUID id, String error);
}
