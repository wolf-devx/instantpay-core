package com.instantpay.core.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Requisição para o serviço de antifraude.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record AntifraudRequest(
        @JsonProperty("transferId") UUID transferId,
        @JsonProperty("payerDocument") String payerDocument,
        @JsonProperty("payeeDocument") String payeeDocument,
        @JsonProperty("amount") BigDecimal amount,
        @JsonProperty("description") String description
) {}