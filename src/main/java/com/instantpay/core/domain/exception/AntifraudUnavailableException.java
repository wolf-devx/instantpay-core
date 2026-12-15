package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando serviço de antifraude está indisponível.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class AntifraudUnavailableException extends DomainException {

    public AntifraudUnavailableException(String message) {
        super("ANTIFRAUD_UNAVAILABLE",
                String.format("Serviço de antifraude indisponível: %s", message));
    }

    public AntifraudUnavailableException(Throwable cause) {
        super("ANTIFRAUD_UNAVAILABLE",
                "Serviço de antifraude indisponível: " + cause.getMessage(), cause);
    }
}