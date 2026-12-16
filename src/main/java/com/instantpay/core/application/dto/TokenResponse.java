package com.instantpay.core.application.dto;

import java.time.Instant;

/**
 * Resposta com tokens de autenticação JWT.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TokenResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn, // segundos
        Instant issuedAt
) {}