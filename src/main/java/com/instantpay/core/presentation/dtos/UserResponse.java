package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.instantpay.core.domain.model.UserType;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response DTO para usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class UserResponse {

    UUID id;
    String document;
    String email;
    String fullName;
    UserType type;
    boolean active;
    @JsonProperty("wallet")
    WalletInfo wallet;
    Instant createdAt;

    @Value
    public static class WalletInfo {
        UUID id;
        BigDecimal balance;
    }
}