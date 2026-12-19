package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando o header {@code Idempotency-Key} é ausente, vazio ou
 * fora do formato aceito.
 *
 * <p>A validação ocorre na borda da API: sem ela, o banco de dados seria o
 * único validador e uma chave longa demais produziria um 409 enganoso
 * ("violação de integridade") em vez de um 400 com causa clara.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class InvalidIdempotencyKeyException extends DomainException {

    public InvalidIdempotencyKeyException(String message) {
        super("INVALID_IDEMPOTENCY_KEY", message);
    }
}
