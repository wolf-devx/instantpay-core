package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response DTO para carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class WalletResponse {

    UUID walletId;
    BigDecimal balance;

    @JsonProperty("previous_balance")
    BigDecimal previousBalance;
}