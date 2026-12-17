package com.instantpay.core.application.port.out;

import com.instantpay.core.application.dto.TransferResponse;

/**
 * Porta de Saída para Verificação de Idempotência.
 *
 * <p>Define o contrato para verificação e armazenamento de chaves de idempotência
 * no Redis com TTL de 24h.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface IdempotencyPort {

    /**
     * Verifica se a chave de idempotência já foi processada.
     *
     * @param key chave de idempotência
     * @return resposta anterior se já processada, null caso contrário
     */
    TransferResponse checkAndStore(String key);

    /**
     * Armazena a resposta de uma transferência processada.
     *
     * @param key chave de idempotência
     * @param response resposta a ser armazenada
     */
    void storeResponse(String key, TransferResponse response);

    /**
     * Remove uma chave de idempotência (para testes).
     */
    void remove(String key);
}