package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando o limite de requisições é excedido.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class RateLimitExceededException extends DomainException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(String rule, long retryAfterSeconds) {
        super("RATE_LIMIT_EXCEEDED",
                String.format("Limite de requisições excedido (regra: %s). Tente novamente em %d segundos.",
                        rule, retryAfterSeconds));
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /**
     * Segundos que o cliente deve aguardar antes de tentar novamente.
     */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
