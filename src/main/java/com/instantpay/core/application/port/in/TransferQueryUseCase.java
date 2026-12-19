package com.instantpay.core.application.port.in;

import com.instantpay.core.application.dto.TransferResponse;

import java.util.List;
import java.util.UUID;

/**
 * Porta de Entrada (Use Case) para consulta de transferências.
 *
 * <p>Todas as consultas são escopadas ao usuário autenticado: o cliente só
 * enxerga as transferências em que participa (pagador ou recebedor).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface TransferQueryUseCase {

    /**
     * Detalha uma transferência.
     *
     * @param transferId ID da transferência
     * @param userId     usuário autenticado
     * @return a transferência
     * @throws com.instantpay.core.domain.exception.TransferNotFoundException
     *         se a transferência não existir ou não envolver o usuário
     */
    TransferResponse findById(UUID transferId, UUID userId);

    /**
     * Lista as transferências em que o usuário participa.
     *
     * @param userId usuário autenticado
     * @param page   página (zero-based)
     * @param size   tamanho da página
     * @return página de transferências
     */
    Page<TransferResponse> list(UUID userId, int page, int size);

    /**
     * Página de resultados.
     *
     * @param content       itens da página
     * @param page          página atual (zero-based)
     * @param size          tamanho da página
     * @param totalElements total de elementos
     * @param totalPages    total de páginas
     */
    record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
