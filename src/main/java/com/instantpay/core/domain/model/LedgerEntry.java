package com.instantpay.core.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Lançamento no ledger de partidas dobradas.
 *
 * <p>O ledger é a fonte de verdade auditável das mutações de saldo. Cada
 * transferência gera dois lançamentos (débito no pagador e crédito no
 * recebedor); cada depósito gera um crédito. Os lançamentos são append-only e
 * gravados na <em>mesma transação</em> que altera o saldo da carteira, de modo
 * que o extrato reproduz exatamente o saldo disponível.
 *
 * <p>O saldo em {@code wallets.balance} é uma projeção (cache) do ledger, e
 * pode ser reconciliado a qualquer momento por
 * {@code SUM(CREDIT) - SUM(DEBIT) = wallets.balance}.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@ToString
public class LedgerEntry {

    private UUID id;

    /**
     * Carteira afetada pelo lançamento.
     */
    private UUID walletId;

    /**
     * Tipo de operação que originou o lançamento.
     */
    private LedgerOriginType originType;

    /**
     * Identificador da operação de origem (depósito ou transferência).
     */
    private UUID originId;

    /**
     * Entrada ou saída de recursos.
     */
    private LedgerEntryType entryType;

    /**
     * Valor do lançamento (sempre positivo).
     */
    private BigDecimal amount;

    /**
     * Saldo da carteira imediatamente após o lançamento.
     */
    private BigDecimal balanceAfter;

    /**
     * Descrição legível do lançamento.
     */
    private String description;

    private Instant createdAt;

    /**
     * Cria um lançamento de crédito.
     */
    public static LedgerEntry credit(UUID walletId, LedgerOriginType originType, UUID originId,
                                     BigDecimal amount, BigDecimal balanceAfter, String description) {
        return LedgerEntry.builder()
                .walletId(walletId)
                .originType(originType)
                .originId(originId)
                .entryType(LedgerEntryType.CREDIT)
                .amount(amount)
                .balanceAfter(balanceAfter)
                .description(description)
                .build();
    }

    /**
     * Cria um lançamento de débito.
     */
    public static LedgerEntry debit(UUID walletId, LedgerOriginType originType, UUID originId,
                                    BigDecimal amount, BigDecimal balanceAfter, String description) {
        return LedgerEntry.builder()
                .walletId(walletId)
                .originType(originType)
                .originId(originId)
                .entryType(LedgerEntryType.DEBIT)
                .amount(amount)
                .balanceAfter(balanceAfter)
                .description(description)
                .build();
    }
}
