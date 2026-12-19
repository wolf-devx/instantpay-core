package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando uma requisição usa uma Idempotency-Key que está
 * sendo processada por outra requisição concorrente.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class IdempotencyConflictException extends DomainException {

    public IdempotencyConflictException(String message) {
        super("IDEMPOTENCY_CONFLICT", message);
    }
}
