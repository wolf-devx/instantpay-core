package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.DepositCommand;
import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.domain.exception.InvalidAmountException;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Implementação do caso de uso para depósito em carteira.
 *
 * <p>Regras de negócio:
 * <ul>
 *   <li>Valor deve ser positivo (>= 0.01)</li>
 *   <li>Atualização transacional do saldo</li>
 *   <li>Retorna saldo anterior e novo saldo</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DepositService implements DepositUseCase {

    private final WalletRepository walletRepository;

    @Override
    @Transactional
    public WalletResponse execute(DepositCommand command, UUID userId) {
        BigDecimal amount = command.amount();

        log.info("Processing deposit for user: {} - amount: {}", userId, amount);

        // Validar valor
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidAmountException(amount, "depósito");
        }

        // Buscar carteira do usuário com lock pessimista
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new WalletNotFoundException(userId));

        BigDecimal previousBalance = wallet.getBalance();

        // Creditar valor
        wallet.credit(amount);
        Wallet savedWallet = walletRepository.save(wallet);

        log.info("Deposit completed for user: {} - previous: {} - new: {}",
                userId, previousBalance, savedWallet.getBalance());

        return new WalletResponse(
                savedWallet.getId(),
                savedWallet.getBalance(),
                previousBalance
        );
    }
}