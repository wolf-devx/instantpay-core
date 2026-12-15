package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando saldo é insuficiente para transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class InsufficientBalanceException extends DomainException {

    public InsufficientBalanceException(java.math.BigDecimal currentBalance, java.math.BigDecimal requestedAmount) {
        super("INSUFFICIENT_BALANCE",
                String.format("Saldo insuficiente. Saldo atual: %s, Valor solicitado: %s",
                        currentBalance, requestedAmount));
    }
}