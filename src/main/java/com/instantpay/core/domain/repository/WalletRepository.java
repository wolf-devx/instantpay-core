package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.Wallet;

import java.util.Optional;
import java.util.UUID;

/**
 * Interface do repositório de Carteiras (Porta de Saída - Domain).
 *
 * <p>Define o contrato para persistência de carteiras. A implementação
 * concreta fica na camada de infrastructure (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface WalletRepository {

    /**
     * Salva uma nova carteira.
     */
    Wallet save(Wallet wallet);

    /**
     * Busca carteira por ID.
     */
    Optional<Wallet> findById(UUID id);

    /**
     * Busca carteira por ID do usuário.
     */
    Optional<Wallet> findByUserId(UUID userId);

    /**
     * Busca carteira por ID com lock pessimista (para débito/crédito concorrente).
     */
    Optional<Wallet> findByIdWithLock(UUID id);

    /**
     * Busca carteira por ID do usuário com lock pessimista.
     */
    Optional<Wallet> findByUserIdWithLock(UUID userId);

    /**
     * Verifica se existe carteira para o usuário.
     */
    boolean existsByUserId(UUID userId);
}