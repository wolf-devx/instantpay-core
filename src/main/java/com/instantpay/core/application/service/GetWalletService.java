package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.GetWalletUseCase;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Implementação do caso de uso para consulta do saldo da carteira.
 *
 * <p>A carteira é localizada pelo ID do usuário (relacionamento 1:1), e não pelo
 * ID da carteira. É uma operação somente leitura, sem lock pessimista.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class GetWalletService implements GetWalletUseCase {

    private static final Logger log = LoggerFactory.getLogger(GetWalletService.class);

    private final WalletRepository walletRepository;

    @Override
    @Transactional(readOnly = true)
    public WalletResponse execute(UUID userId) {
        log.debug("Getting wallet for user: {}", userId);

        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new WalletNotFoundException(userId));

        // Em uma consulta não há "saldo anterior": o campo é omitido da resposta.
        return new WalletResponse(
                wallet.getId(),
                wallet.getBalance(),
                null,
                wallet.getVersion()
        );
    }
}
