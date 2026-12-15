package com.instantpay.core.application.port.in;

import com.instantpay.core.application.dto.DepositCommand;
import com.instantpay.core.application.dto.WalletResponse;

import java.util.UUID;

/**
 * Porta de Entrada (Use Case) para Depósito em Carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface DepositUseCase {

    /**
     * Executa o depósito na carteira do usuário autenticado.
     *
     * @param command dados do depósito
     * @param userId ID do usuário autenticado (extraído do JWT)
     * @return resposta com saldo atualizado
     * @throws WalletNotFoundException se carteira não existir
     * @throws InvalidAmountException se valor for inválido
     */
    WalletResponse execute(DepositCommand command, UUID userId);
}