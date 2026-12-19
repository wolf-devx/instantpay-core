package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.domain.model.OutboxStatus;
import com.instantpay.core.domain.repository.OutboxRepository;
import com.instantpay.core.infrastructure.jpa.entity.OutboxEventEntity;
import com.instantpay.core.infrastructure.jpa.mapper.OutboxEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Implementação do OutboxRepository usando Spring Data JPA.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class OutboxRepositoryImpl implements OutboxRepository {

    private final OutboxEventJpaRepository jpaRepository;
    private final OutboxEventMapper mapper;

    @Override
    @Transactional
    public OutboxEvent save(OutboxEvent event) {
        OutboxEventEntity entity = mapper.toEntity(event);
        OutboxEventEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    @Transactional
    public List<OutboxEvent> claimPending(Instant now, int limit, Instant visibilityUntil) {
        List<OutboxEventEntity> ready = jpaRepository.findReadyForPublishing(
                List.of(OutboxStatus.PENDING, OutboxStatus.PROCESSING),
                now,
                PageRequest.of(0, limit));

        for (OutboxEventEntity entity : ready) {
            entity.setStatus(OutboxStatus.PROCESSING);
            entity.setAttempts(entity.getAttempts() + 1);
            entity.setNextAttemptAt(visibilityUntil);
        }
        if (!ready.isEmpty()) {
            jpaRepository.saveAll(ready);
        }
        return ready.stream().map(mapper::toDomain).toList();
    }

    @Override
    @Transactional
    public void markPublished(UUID id, Instant publishedAt) {
        jpaRepository.findById(id).ifPresent(entity -> {
            entity.setStatus(OutboxStatus.PUBLISHED);
            entity.setPublishedAt(publishedAt);
            entity.setLastError(null);
            jpaRepository.save(entity);
        });
    }

    @Override
    @Transactional
    public void markRetry(UUID id, String error, Instant nextAttemptAt) {
        jpaRepository.findById(id).ifPresent(entity -> {
            entity.setStatus(OutboxStatus.PENDING);
            entity.setLastError(truncate(error));
            entity.setNextAttemptAt(nextAttemptAt);
            jpaRepository.save(entity);
        });
    }

    @Override
    @Transactional
    public void markFailed(UUID id, String error) {
        jpaRepository.findById(id).ifPresent(entity -> {
            entity.setStatus(OutboxStatus.FAILED);
            entity.setLastError(truncate(error));
            jpaRepository.save(entity);
        });
    }

    private String truncate(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 500 ? error.substring(0, 500) : error;
    }
}
