package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.infrastructure.jpa.entity.TransferEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA Repository para TransferEntity.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
public interface TransferJpaRepository extends JpaRepository<TransferEntity, UUID> {

    Optional<TransferEntity> findByIdempotencyKey(String idempotencyKey);

    List<TransferEntity> findByPayerWalletId(UUID payerWalletId);

    List<TransferEntity> findByPayeeWalletId(UUID payeeWalletId);

    List<TransferEntity> findByStatus(TransferStatus status);

    @Query("SELECT t FROM TransferEntity t WHERE t.payerWallet.id = :payerWalletId AND t.status = :status")
    List<TransferEntity> findByPayerWalletIdAndStatus(@Param("payerWalletId") UUID payerWalletId,
                                                       @Param("status") TransferStatus status);

    boolean existsByIdempotencyKey(String idempotencyKey);

    long countByPayerWalletId(UUID payerWalletId);
}