package com.instantpay.core.presentation.dtos;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response DTO para carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record WalletResponse(
        UUID walletId,
        BigDecimal balance,
        BigDecimal previousBalance,
        Long version
) {}