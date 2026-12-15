package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface do repositório de Transferências (Porta de Saída - Domain).
 *
 * <p>Define o contrato para persistência de transferências. A implementação
 * concreta fica na camada de infrastructure (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface TransferRepository {

    /**
     * Salva uma nova transferência.
     */
    Transfer save(Transfer transfer);

    /**
     * Busca transferência por ID.
     */
    Optional<Transfer> findById(UUID id);

    /**
     * Busca transferência por chave de idempotência.
     */
    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    /**
     * Busca transferências por carteira do pagador.
     */
    List<Transfer> findByPayerWalletId(UUID payerWalletId);

    /**
     * Busca transferências por carteira do recebedor.
     */
    List<Transfer> findByPayeeWalletId(UUID payeeWalletId);

    /**
     * Busca transferências por status.
     */
    List<Transfer> findByStatus(TransferStatus status);

    /**
     * Busca transferências por carteira e status.
     */
    List<Transfer> findByPayerWalletIdAndStatus(UUID payerWalletId, TransferStatus status);

    /**
     * Verifica se existe transferência com a chave de idempotência.
     */
    boolean existsByIdempotencyKey(String idempotencyKey);

    /**
     * Conta transferências por carteira do pagador.
     */
    long countByPayerWalletId(UUID payerWalletId);
}