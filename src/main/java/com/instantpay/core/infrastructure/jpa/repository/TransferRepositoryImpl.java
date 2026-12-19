package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.repository.TransferRepository;
import com.instantpay.core.infrastructure.jpa.entity.TransferEntity;
import com.instantpay.core.infrastructure.jpa.mapper.TransferMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação do TransferRepository usando Spring Data JPA.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class TransferRepositoryImpl implements TransferRepository {

    private final TransferJpaRepository jpaRepository;
    private final TransferMapper mapper;

    @Override
    public Transfer save(Transfer transfer) {
        TransferEntity entity = mapper.toEntity(transfer);
        TransferEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Transfer> findById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Transfer> findByIdempotencyKey(UUID payerUserId, String idempotencyKey) {
        return jpaRepository.findByPayerUserIdAndIdempotencyKey(payerUserId, idempotencyKey)
                .map(mapper::toDomain);
    }

    @Override
    public Optional<Transfer> findByIdForParticipant(UUID transferId, UUID userId) {
        return jpaRepository.findByIdForParticipant(transferId, userId).map(mapper::toDomain);
    }

    @Override
    public List<Transfer> findByParticipant(UUID userId, int limit, int offset) {
        return jpaRepository.findByParticipant(userId, PageRequest.of(Math.max(offset, 0), Math.max(limit, 1)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByParticipant(UUID userId) {
        return jpaRepository.countByParticipant(userId);
    }
}
