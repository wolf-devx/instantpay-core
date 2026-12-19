package com.instantpay.core.domain.model;

/**
 * Tipo do lançamento no ledger (partidas dobradas).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public enum LedgerEntryType {

    /**
     * Entrada de recursos na carteira.
     */
    CREDIT,

    /**
     * Saída de recursos da carteira.
     */
    DEBIT
}
