package com.instantpay.core.application.port.in;

import com.instantpay.core.application.dto.TransferCommand;
import com.instantpay.core.application.dto.TransferResponse;

import java.util.UUID;

/**
 * Porta de Entrada (Use Case) para Transferência Instantânea.
 *
 * <p>Regras de negócio:
 * <ul>
 *   <li>Idempotência via header Idempotency-Key</li>
 *   <li>Usuário MERCHANT não pode enviar transferências</li>
 *   <li>Validação de saldo do pagador</li>
 *   <li>Não permitir transferência para si mesmo</li>
 *   <li>Autorização via Antifraude (WireMock)</li>
 *   <li>Atomicidade: débito + crédito em única transação</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface TransferUseCase {

    /**
     * Executa a transferência instantânea.
     *
     * @param command dados da transferência
     * @param idempotencyKey chave de idempotência (header)
     * @param userId ID do usuário autenticado (pagador)
     * @return resposta da transferência
     * @throws IdempotencyConflictException se a mesma chave ainda estiver em processamento
     * @throws MerchantCannotSendException se pagador for MERCHANT
     * @throws InsufficientBalanceException se saldo insuficiente
     * @throws SelfTransferNotAllowedException se pagador == recebedor
     * @throws AntifraudRejectedException se antifraude negar
     * @throws AntifraudUnavailableException se antifraude indisponível
     * @throws PayeeNotFoundException se recebedor não existir
     */
    TransferResponse execute(TransferCommand command, String idempotencyKey, UUID userId);
}