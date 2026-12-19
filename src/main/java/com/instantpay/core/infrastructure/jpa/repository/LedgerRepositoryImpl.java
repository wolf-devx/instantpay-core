package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.LedgerEntry;
import com.instantpay.core.domain.repository.LedgerRepository;
import com.instantpay.core.infrastructure.jpa.entity.LedgerEntryEntity;
import com.instantpay.core.infrastructure.jpa.mapper.LedgerEntryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Implementação JPA do LedgerRepository.
 *
 * <p>O ledger é append-only: {@link #append(LedgerEntry)} é a única operação de
 * escrita e os lançamentos são gravados na mesma transação que altera o saldo
 * da carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class LedgerRepositoryImpl implements LedgerRepository {

    private final LedgerEntryJpaRepository jpaRepository;
    private final LedgerEntryMapper mapper;

    @Override
    public LedgerEntry append(LedgerEntry entry) {
        LedgerEntryEntity entity = mapper.toEntity(entry);
        LedgerEntryEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public List<LedgerEntry> findByWalletId(UUID walletId, int limit, int offset) {
        return jpaRepository.findByWalletIdOrderByCreatedAtDesc(
                        walletId, PageRequest.of(Math.max(offset, 0), Math.max(limit, 1)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByWalletId(UUID walletId) {
        return jpaRepository.countByWalletId(walletId);
    }

    @Override
    public BigDecimal totalBalanceByWalletId(UUID walletId) {
        return jpaRepository.totalBalanceByWalletId(walletId);
    }
}
