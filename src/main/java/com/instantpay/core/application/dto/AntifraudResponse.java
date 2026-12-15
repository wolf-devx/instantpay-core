package com.instantpay.core.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

import java.time.Instant;
import java.util.UUID;

/**
 * Resposta do serviço de antifraude.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class AntifraudResponse {

    @JsonProperty("authorized")
    boolean authorized;

    @JsonProperty("transactionId")
    UUID transactionId;

    @JsonProperty("reason")
    String reason;

    @JsonProperty("riskScore")
    Integer riskScore;

    @JsonProperty("timestamp")
    Instant timestamp;

    @JsonProperty("details")
    String details;

    public boolean isApproved() {
        return authorized;
    }

    public boolean isDenied() {
        return !authorized;
    }
}