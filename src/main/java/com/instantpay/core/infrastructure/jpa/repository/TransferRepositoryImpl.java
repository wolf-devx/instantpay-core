package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.domain.repository.TransferRepository;
import com.instantpay.core.infrastructure.jpa.entity.TransferEntity;
import com.instantpay.core.infrastructure.jpa.mapper.TransferMapper;
import lombok.RequiredArgsConstructor;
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
    public Optional<Transfer> findByIdempotencyKey(String idempotencyKey) {
        return jpaRepository.findByIdempotencyKey(idempotencyKey).map(mapper::toDomain);
    }

    @Override
    public List<Transfer> findByPayerWalletId(UUID payerWalletId) {
        return jpaRepository.findByPayerWalletId(payerWalletId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Transfer> findByPayeeWalletId(UUID payeeWalletId) {
        return jpaRepository.findByPayeeWalletId(payeeWalletId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Transfer> findByStatus(TransferStatus status) {
        return jpaRepository.findByStatus(status).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Transfer> findByPayerWalletIdAndStatus(UUID payerWalletId, TransferStatus status) {
        return jpaRepository.findByPayerWalletIdAndStatus(payerWalletId, status).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public boolean existsByIdempotencyKey(String idempotencyKey) {
        return jpaRepository.existsByIdempotencyKey(idempotencyKey);
    }

    @Override
    public long countByPayerWalletId(UUID payerWalletId) {
        return jpaRepository.countByPayerWalletId(payerWalletId);
    }
}