package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.OutboxStatus;
import com.instantpay.core.infrastructure.jpa.entity.OutboxEventEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Repositório Spring Data da outbox transacional.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, UUID> {

    /**
     * Eventos prontos para publicação (PENDING ou PROCESSING expirado).
     *
     * <p>O lock pessimista impede que dois pollers reservem o mesmo evento.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT e FROM OutboxEventEntity e
            WHERE e.status IN (:statuses) AND e.nextAttemptAt <= :now
            ORDER BY e.createdAt ASC
            """)
    List<OutboxEventEntity> findReadyForPublishing(
            @Param("statuses") List<OutboxStatus> statuses,
            @Param("now") Instant now,
            Pageable pageable);
}
