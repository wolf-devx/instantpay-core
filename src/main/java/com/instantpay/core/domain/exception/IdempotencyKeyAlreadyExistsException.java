package com.instantpay.core.domain.exception;

import com.instantpay.core.application.dto.TransferResponse;

/**
 * Exceção lançada quando chave de idempotência já foi processada.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class IdempotencyKeyAlreadyExistsException extends DomainException {

    private final TransferResponse previousResponse;

    public IdempotencyKeyAlreadyExistsException(String key, TransferResponse previousResponse) {
        super("IDEMPOTENCY_KEY_ALREADY_EXISTS",
                String.format("Chave de idempotência já processada: %s", key));
        this.previousResponse = previousResponse;
    }

    public TransferResponse getPreviousResponse() {
        return previousResponse;
    }
}