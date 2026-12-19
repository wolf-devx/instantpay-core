package com.instantpay.core.domain.exception;

import java.util.UUID;

/**
 * Exceção lançada quando uma transferência não é encontrada para o usuário
 * solicitante.
 *
 * <p>A mensagem não revela se a transferência existe para outro usuário: a
 * resposta é sempre 404, evitando enumeração de operações alheias.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class TransferNotFoundException extends DomainException {

    public TransferNotFoundException(UUID transferId) {
        super("TRANSFER_NOT_FOUND", "Transferência não encontrada: " + transferId);
    }
}
