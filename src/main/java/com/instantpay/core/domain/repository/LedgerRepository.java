package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.LedgerEntry;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Porta de saída para o ledger de partidas dobradas.
 *
 * <p>O ledger é append-only: não existe operação de atualização ou remoção de
 * lançamentos. A única operação de escrita é {@link #append(LedgerEntry)}.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface LedgerRepository {

    /**
     * Grava um lançamento no ledger.
     */
    LedgerEntry append(LedgerEntry entry);

    /**
     * Lista os lançamentos de uma carteira, do mais recente para o mais antigo.
     *
     * @param walletId carteira
     * @param limit    quantidade máxima de lançamentos
     * @param offset   deslocamento da paginação
     */
    List<LedgerEntry> findByWalletId(UUID walletId, int limit, int offset);

    /**
     * Conta os lançamentos de uma carteira.
     */
    long countByWalletId(UUID walletId);

    /**
     * Calcula o saldo líquido do ledger de uma carteira
     * ({@code SUM(CREDIT) - SUM(DEBIT)}).
     *
     * <p>Usado na reconciliação contra {@code wallets.balance}.
     */
    BigDecimal totalBalanceByWalletId(UUID walletId);
}
