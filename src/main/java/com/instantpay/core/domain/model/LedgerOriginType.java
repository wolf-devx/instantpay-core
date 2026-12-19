package com.instantpay.core.domain.model;

/**
 * Origem de um lançamento no ledger.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public enum LedgerOriginType {

    /**
     * Lançamento originado por um depósito na carteira.
     */
    DEPOSIT,

    /**
     * Lançamento originado por uma transferência entre carteiras.
     */
    TRANSFER
}
