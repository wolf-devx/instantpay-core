package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.Transfer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface do repositório de Transferências (Porta de Saída - Domain).
 *
 * <p>Define o contrato para persistência de transferências. A implementação
 * concreta fica na camada de infrastructure (JPA).
 *
 * <p><strong>Escopo de idempotência:</strong> a chave de idempotência pertence
 * ao par (pagador, operação). Todas as consultas por chave exigem o pagador,
 * de modo que uma chave usada por um cliente jamais exponha (nem bloqueie) o
 * desfecho de uma operação de outro cliente.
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
     * Busca transferência pela chave de idempotência <strong>do pagador</strong>.
     *
     * @param payerUserId     usuário pagador (dono da chave)
     * @param idempotencyKey  chave de idempotência
     */
    Optional<Transfer> findByIdempotencyKey(UUID payerUserId, String idempotencyKey);

    /**
     * Busca transferência por ID, restrita às transferências em que o usuário
     * participa (pagador ou recebedor).
     */
    Optional<Transfer> findByIdForParticipant(UUID transferId, UUID userId);

    /**
     * Lista as transferências em que o usuário participa (pagador ou recebedor),
     * da mais recente para a mais antiga.
     *
     * @param userId usuário autenticado
     * @param limit  quantidade máxima de itens
     * @param offset deslocamento da paginação
     */
    List<Transfer> findByParticipant(UUID userId, int limit, int offset);

    /**
     * Conta as transferências em que o usuário participa.
     */
    long countByParticipant(UUID userId);
}
