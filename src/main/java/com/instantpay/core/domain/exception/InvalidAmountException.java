package com.instantpay.core.domain.exception;

import java.math.BigDecimal;

/**
 * Exceção lançada quando valor é inválido.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class InvalidAmountException extends DomainException {

    public InvalidAmountException(String message) {
        super("INVALID_AMOUNT", message);
    }

    public InvalidAmountException(BigDecimal amount, String operation) {
        super("INVALID_AMOUNT",
                String.format("Valor inválido para %s: %s. Valor deve ser positivo.", operation, amount));
    }
}