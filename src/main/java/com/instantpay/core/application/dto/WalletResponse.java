package com.instantpay.core.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Resposta com informações da carteira.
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