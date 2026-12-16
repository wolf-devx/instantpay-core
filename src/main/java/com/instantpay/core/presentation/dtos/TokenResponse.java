package com.instantpay.core.presentation.dtos;

import java.time.Instant;

/**
 * Response DTO para tokens de autenticação.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TokenResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        Instant issuedAt
) {}