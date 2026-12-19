package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.DepositCommand;
import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.domain.exception.InvalidAmountException;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.LedgerEntry;
import com.instantpay.core.domain.model.LedgerOriginType;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.LedgerRepository;
import com.instantpay.core.domain.repository.WalletRepository;
import com.instantpay.core.domain.valueobject.Money;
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
 *   <li>Valor deve ser positivo (>= 0.01) e ter no máximo 2 casas decimais</li>
 *   <li>Atualização transacional do saldo com lock pessimista</li>
 *   <li>Lançamento no ledger de partidas dobradas, na mesma transação</li>
 *   <li>Retorna saldo anterior e novo saldo</li>
 * </ul>
 *
 * <p><strong>Concorrência:</strong> a carteira é obtida com
 * {@code PESSIMISTIC_WRITE}. Sem esse lock, dois depósitos simultâneos que
 * lêm o mesmo saldo resultariam em atualização perdida (o segundo
 * {@code UPDATE} falharia por versionamento otimista e a operação retornaria
 * erro 500, com o dinheiro do cliente simplesmente não creditado).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class DepositService implements DepositUseCase {

    private static final Logger log = LoggerFactory.getLogger(DepositService.class);

    private final WalletRepository walletRepository;
    private final LedgerRepository ledgerRepository;

    @Override
    @Transactional
    public WalletResponse execute(DepositCommand command, UUID userId) {
        BigDecimal amount = Money.normalize(command.amount(), "depósito");

        log.info("Deposit requested: userId={}, amount={}", userId, amount);

        if (amount.signum() <= 0) {
            throw new InvalidAmountException("Valor do depósito deve ser positivo");
        }

        // A carteira é localizada pelo ID do usuário (relacionamento 1:1),
        // e não pelo ID da carteira. O lock pessimista serializa depósitos
        // concorrentes na mesma carteira.
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new WalletNotFoundException(userId));

        BigDecimal previousBalance = wallet.getBalance();
        wallet.credit(amount);
        Wallet savedWallet = walletRepository.save(wallet);

        // Lançamento no ledger (fonte de verdade auditável), na mesma transação.
        UUID depositId = UUID.randomUUID();
        ledgerRepository.append(LedgerEntry.credit(
                savedWallet.getId(),
                LedgerOriginType.DEPOSIT,
                depositId,
                amount,
                savedWallet.getBalance(),
                command.description() != null ? command.description() : "Depósito"));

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
