package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.infrastructure.jpa.entity.LedgerEntryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA Repository para LedgerEntryEntity.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
public interface LedgerEntryJpaRepository extends JpaRepository<LedgerEntryEntity, UUID> {

    /**
     * Lançamentos de uma carteira, do mais recente para o mais antigo.
     */
    List<LedgerEntryEntity> findByWalletIdOrderByCreatedAtDesc(UUID walletId, Pageable pageable);

    /**
     * Quantidade de lançamentos de uma carteira.
     */
    long countByWalletId(UUID walletId);

    /**
     * Saldo líquido do ledger ({@code SUM(CREDIT) - SUM(DEBIT)}).
     *
     * <p>Usado na reconciliação contra {@code wallets.balance}.
     */
    @Query("""
            SELECT COALESCE(SUM(CASE WHEN l.entryType = com.instantpay.core.domain.model.LedgerEntryType.CREDIT
                                     THEN l.amount ELSE -l.amount END), 0)
            FROM LedgerEntryEntity l
            WHERE l.walletId = :walletId
            """)
    BigDecimal totalBalanceByWalletId(@Param("walletId") UUID walletId);
}
