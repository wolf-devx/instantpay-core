package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando recebedor não é encontrado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class PayeeNotFoundException extends DomainException {

    public PayeeNotFoundException(String document) {
        super("PAYEE_NOT_FOUND",
                String.format("Recebedor não encontrado com documento: %s", document));
    }
}