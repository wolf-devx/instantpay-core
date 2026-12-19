package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando timeout na chamada ao antifraude.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class AntifraudTimeoutException extends DomainException {

    public AntifraudTimeoutException(long timeoutMs) {
        super("ANTIFRAUD_TIMEOUT",
                String.format("Timeout ao consultar antifraude (%d ms)", timeoutMs));
    }

    public AntifraudTimeoutException(String message) {
        super("ANTIFRAUD_TIMEOUT", message);
    }

    public AntifraudTimeoutException(Throwable cause) {
        super("ANTIFRAUD_TIMEOUT", "Timeout ao consultar antifraude", cause);
    }
}
