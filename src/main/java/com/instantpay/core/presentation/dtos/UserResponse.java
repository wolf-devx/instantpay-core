package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.UserType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response DTO para usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record UserResponse(
        UUID id,
        String document,
        String email,
        String fullName,
        UserType type,
        boolean active,
        @JsonProperty("wallet") WalletInfo wallet,
        Instant createdAt
) {
    public record WalletInfo(
            UUID id,
            BigDecimal balance
    ) {}
}