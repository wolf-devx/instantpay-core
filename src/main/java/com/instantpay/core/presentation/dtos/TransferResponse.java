package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.TransferStatus;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response DTO para transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class TransferResponse {

    UUID transferId;
    UUID payerWalletId;
    UUID payeeWalletId;
    BigDecimal amount;
    String description;
    TransferStatus status;
    String antifraudTransactionId;
    String antifraudReason;
    Integer antifraudRiskScore;

    @JsonProperty("payer_new_balance")
    BigDecimal payerNewBalance;

    @JsonProperty("payee_new_balance")
    BigDecimal payeeNewBalance;

    Instant createdAt;
    Instant completedAt;
}