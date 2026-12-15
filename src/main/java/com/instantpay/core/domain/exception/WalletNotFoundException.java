package com.instantpay.core.domain.exception;

import java.util.UUID;

/**
 * Exceção lançada quando carteira não é encontrada.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class WalletNotFoundException extends DomainException {

    public WalletNotFoundException(String identifier) {
        super("WALLET_NOT_FOUND",
                String.format("Carteira não encontrada para: %s", identifier));
    }

    public WalletNotFoundException(UUID walletId) {
        super("WALLET_NOT_FOUND",
                String.format("Carteira não encontrada com ID: %s", walletId));
    }
}