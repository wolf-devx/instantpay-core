package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando serviço de antifraude está indisponível.
 *
 * <p><strong>Sanitização:</strong> a mensagem pública devolvida ao cliente é
 * sempre curta e estável. O detalhe técnico (corpo HTTP devolvido pelo
 * provedor externo, stack trace, URLs internas) permanece apenas na causa
 * encadeada e nos logs do servidor. Isso evita tanto o vazamento de
 * informação interna quanto a persistência de payloads extensos — que
 * historically estouravam o limite da coluna {@code failure_reason} e
 * convertiam uma falha de dependência externa em erro de integridade (409).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class AntifraudUnavailableException extends DomainException {

    /**
     * Mensagem pública, estável e curta.
     */
    public static final String PUBLIC_MESSAGE = "Serviço de antifraude indisponível";

    /**
     * Limite do detalhe técnico anexado à mensagem pública.
     */
    private static final int MAX_DETAIL_LENGTH = 200;

    public AntifraudUnavailableException(String message) {
        super("ANTIFRAUD_UNAVAILABLE", format(message));
    }

    public AntifraudUnavailableException(Throwable cause) {
        super("ANTIFRAUD_UNAVAILABLE", PUBLIC_MESSAGE, cause);
    }

    private AntifraudUnavailableException(String fullMessage, boolean alreadyFormatted) {
        super("ANTIFRAUD_UNAVAILABLE", fullMessage);
    }

    /**
     * Reconstrói a exceção com a mensagem completa já formatada (replay de
     * resposta cacheada de idempotência), sem prefixar novamente.
     */
    public static AntifraudUnavailableException fromFormattedMessage(String fullMessage) {
        String safe = (fullMessage == null || fullMessage.isBlank()) ? PUBLIC_MESSAGE : fullMessage;
        return new AntifraudUnavailableException(safe, true);
    }

    private static String format(String detail) {
        if (detail == null || detail.isBlank()) {
            return PUBLIC_MESSAGE;
        }
        String sanitized = detail.length() > MAX_DETAIL_LENGTH
                ? detail.substring(0, MAX_DETAIL_LENGTH)
                : detail;
        return PUBLIC_MESSAGE + ": " + sanitized;
    }
}
