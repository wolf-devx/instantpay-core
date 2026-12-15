package com.instantpay.core.application.dto;

import lombok.Value;

import java.time.Instant;

/**
 * Resposta com tokens de autenticação JWT.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class TokenResponse {

    String accessToken;
    String refreshToken;
    String tokenType;
    long expiresIn; // segundos
    Instant issuedAt;
}