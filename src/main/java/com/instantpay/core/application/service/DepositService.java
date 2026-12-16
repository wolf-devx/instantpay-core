package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.DepositCommand;
import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.domain.exception.InvalidAmountException;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
public class DepositService implements DepositUseCase {

    private static final Logger log = LoggerFactory.getLogger(DepositService.class);

    private final WalletRepository walletRepository;

    @Override
    @Transactional
    public WalletResponse execute(DepositCommand command, UUID userId) {
        BigDecimal amount = command.amount();

        log.info("Deposit requested: userId={}, amount={}", userId, amount);

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidAmountException("Valor do depósito deve ser positivo");
        }

        // A carteira é localizada pelo ID do usuário (relacionamento 1:1),
        // e não pelo ID da carteira.
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new WalletNotFoundException(userId));

        BigDecimal previousBalance = wallet.getBalance();
        wallet.credit(amount);
        Wallet savedWallet = walletRepository.save(wallet);

        log.info("Deposit completed: userId={}, previousBalance={}, newBalance={}",
                userId, previousBalance, savedWallet.getBalance());

        return new WalletResponse(
                savedWallet.getId(),
                savedWallet.getBalance(),
                previousBalance,
                savedWallet.getVersion()
        );
    }
}