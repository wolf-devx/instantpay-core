package com.instantpay.core.application.port.out;

import com.instantpay.core.application.dto.IdempotencyKey;
import com.instantpay.core.application.dto.TransferResponse;

/**
 * Porta de Saída para Verificação de Idempotência.
 *
 * <p>Define o contrato para reserva atômica e armazenamento de resultados de
 * idempotência no Redis com TTL configurável (24h por padrão).
 *
 * <p><strong>Escopo obrigatório:</strong> toda operação desta porta recebe uma
 * {@link IdempotencyKey}, que carrega o dono (usuário autenticado) da chave.
 * A implementação é responsável por isolar o cache por dono — a chave crua do
 * cliente nunca é usada como namespace global.
 *
 * <p>Fluxo:
 * <ol>
 *   <li>{@link #tryReserve(IdempotencyKey)} tenta reservar a chave atomicamente (SET NX).
 *       - Se já concluída/falha: devolve o resultado cacheado.
 *       - Se em processamento: devolve {@link InProgress}.
 *       - Se reservada por esta requisição: devolve {@link Acquired} com token.</li>
 *   <li>Ao final da transação, grava o desfecho com {@link #storeResponse} ou
 *       {@link #storeFailure}; em rollback, libera a reserva com {@link #release}.</li>
 * </ol>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface IdempotencyPort {

    /**
     * Resultado da tentativa de reserva de uma chave de idempotência.
     */
    sealed interface ReservationResult permits Acquired, InProgress, CachedSuccess, CachedFailure {
    }

    /**
     * A chave foi reservada por esta requisição; o processamento pode seguir.
     *
     * @param token identificador único da reserva para liberação segura
     */
    record Acquired(String token) implements ReservationResult {
    }

    /**
     * Outra requisição está processando a mesma chave neste momento.
     */
    record InProgress() implements ReservationResult {
    }

    /**
     * A transferência já foi concluída; devolve a resposta original.
     */
    record CachedSuccess(TransferResponse response) implements ReservationResult {
    }

    /**
     * A transferência já falhou; devolve os dados da falha para replay do erro.
     */
    record CachedFailure(Failure failure) implements ReservationResult {
    }

    /**
     * Dados de uma falha de transferência persistida/cacheada.
     *
     * @param errorCode código do erro (ex.: ANTIFRAUD_REJECTED, ANTIFRAUD_TIMEOUT, ANTIFRAUD_UNAVAILABLE)
     * @param message mensagem completa da exceção original
     * @param antifraudTransactionId id da transação no antifraude (quando houver)
     * @param reason motivo retornado pelo antifraude (quando houver)
     * @param riskScore score de risco retornado pelo antifraude (quando houver)
     */
    record Failure(
            String errorCode,
            String message,
            String antifraudTransactionId,
            String reason,
            Integer riskScore
    ) {
    }

    /**
     * Tenta reservar a chave atomicamente.
     *
     * @param key chave de idempotência com escopo de dono
     * @return resultado da reserva (adquirida, em andamento ou cacheada)
     */
    ReservationResult tryReserve(IdempotencyKey key);

    /**
     * Armazena a resposta de uma transferência concluída com sucesso.
     *
     * @param key      chave de idempotência com escopo de dono
     * @param token    token da reserva (garante que só o dono da chave grava)
     * @param response resposta a ser armazenada
     */
    void storeResponse(IdempotencyKey key, String token, TransferResponse response);

    /**
     * Armazena o desfecho de uma transferência que falhou, permitindo replay do erro.
     *
     * @param key    chave de idempotência com escopo de dono
     * @param token  token da reserva (garante que só o dono da chave grava)
     * @param failure dados da falha
     */
    void storeFailure(IdempotencyKey key, String token, Failure failure);

    /**
     * Libera a reserva (somente se a chave ainda pertencer ao token informado).
     *
     * @param key   chave de idempotência com escopo de dono
     * @param token token retornado em {@link Acquired}
     */
    void release(IdempotencyKey key, String token);
}
