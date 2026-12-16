package com.instantpay.core.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Resposta de transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TransferResponse(
        UUID transferId,
        UUID payerWalletId,
        UUID payeeWalletId,
        BigDecimal amount,
        String description,
        TransferStatus status,
        String antifraudTransactionId,
        String antifraudReason,
        Integer antifraudRiskScore,
        @JsonProperty("payerNewBalance") BigDecimal payerNewBalance,
        @JsonProperty("payeeNewBalance") BigDecimal payeeNewBalance,
        Instant createdAt,
        Instant completedAt
) {}