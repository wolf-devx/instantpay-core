package com.instantpay.core.presentation.dtos;

import com.instantpay.core.domain.model.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response DTO para transferência.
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
        BigDecimal payerNewBalance,
        BigDecimal payeeNewBalance,
        Instant createdAt,
        Instant completedAt
) {}