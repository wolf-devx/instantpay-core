package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

import java.time.Instant;

/**
 * Response DTO para tokens de autenticação.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class TokenResponse {

    @JsonProperty("access_token")
    String accessToken;

    @JsonProperty("refresh_token")
    String refreshToken;

    @JsonProperty("token_type")
    String tokenType;

    @JsonProperty("expires_in")
    long expiresIn;

    @JsonProperty("issued_at")
    Instant issuedAt;
}