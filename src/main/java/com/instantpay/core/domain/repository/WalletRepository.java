package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.Wallet;

import java.util.Optional;
import java.util.UUID;

/**
 * Interface do repositório de Carteiras (Porta de Saída - Domain).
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
     * Busca carteira por ID do usuário <strong>com lock pessimista</strong>
     * (PESSIMISTIC_WRITE), para débito/crédito concorrente.
     *
     * <p>O lock é aplicado apenas sobre a linha de {@code wallets}, evitando
     * que o depósito concorra com o lock de usuário acquisitionado pelo fluxo
     * de transferência (que trava as carteiras na ordem crescente de ID).
     */
    Optional<Wallet> findByUserIdWithLock(UUID userId);

    /**
     * Busca carteira por ID com lock pessimista (para débito/crédito concorrente).
     */
    Optional<Wallet> findByIdWithLock(UUID id);
}
