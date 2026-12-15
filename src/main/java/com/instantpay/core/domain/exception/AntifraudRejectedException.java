package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando antifraude nega a transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class AntifraudRejectedException extends DomainException {

    private final String antifraudTransactionId;
    private final String reason;
    private final Integer riskScore;

    public AntifraudRejectedException(String antifraudTransactionId, String reason, Integer riskScore) {
        super("ANTIFRAUD_REJECTED",
                String.format("Transferência negada pelo antifraude. Motivo: %s, Risk Score: %d",
                        reason, riskScore));
        this.antifraudTransactionId = antifraudTransactionId;
        this.reason = reason;
        this.riskScore = riskScore;
    }

    public String getAntifraudTransactionId() {
        return antifraudTransactionId;
    }

    public String getReason() {
        return reason;
    }

    public Integer getRiskScore() {
        return riskScore;
    }
}