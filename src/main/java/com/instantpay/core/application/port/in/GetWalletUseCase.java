package com.instantpay.core.application.port.in;

import com.instantpay.core.application.dto.WalletResponse;

import java.util.UUID;

/**
 * Porta de Entrada (Use Case) para consulta da carteira do usuário autenticado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface GetWalletUseCase {

    /**
     * Consulta a carteira do usuário autenticado.
     *
     * @param userId ID do usuário autenticado (extraído do JWT)
     * @return resposta com os dados atuais da carteira
     * @throws com.instantpay.core.domain.exception.WalletNotFoundException se a carteira não existir
     */
    WalletResponse execute(UUID userId);
}
