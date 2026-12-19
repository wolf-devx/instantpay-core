package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.infrastructure.jpa.entity.TransferEntity;
import org.springframework.data.domain.Pageable;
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

    /**
     * Busca a transferência pela chave de idempotência <strong>do pagador</strong>.
     *
     * <p>O filtro por pagador é o que impede que a chave de um cliente revele
     * ou bloqueie a operação de outro cliente.
     */
    @Query("""
            SELECT t FROM TransferEntity t
            WHERE t.payerWallet.user.id = :payerUserId
              AND t.idempotencyKey = :idempotencyKey
            """)
    Optional<TransferEntity> findByPayerUserIdAndIdempotencyKey(
            @Param("payerUserId") UUID payerUserId,
            @Param("idempotencyKey") String idempotencyKey);

    /**
     * Busca transferência por ID, restrita às transferências em que o usuário
     * participa (pagador ou recebedor).
     */
    @Query("""
            SELECT t FROM TransferEntity t
            WHERE t.id = :transferId
              AND (t.payerWallet.user.id = :userId OR t.payeeWallet.user.id = :userId)
            """)
    Optional<TransferEntity> findByIdForParticipant(
            @Param("transferId") UUID transferId,
            @Param("userId") UUID userId);

    /**
     * Transferências em que o usuário participa (pagador ou recebedor).
     */
    @Query("""
            SELECT t FROM TransferEntity t
            WHERE t.payerWallet.user.id = :userId OR t.payeeWallet.user.id = :userId
            ORDER BY t.createdAt DESC, t.id DESC
            """)
    List<TransferEntity> findByParticipant(@Param("userId") UUID userId, Pageable pageable);

    /**
     * Quantidade de transferências em que o usuário participa.
     */
    @Query("""
            SELECT COUNT(t) FROM TransferEntity t
            WHERE t.payerWallet.user.id = :userId OR t.payeeWallet.user.id = :userId
            """)
    long countByParticipant(@Param("userId") UUID userId);
}
