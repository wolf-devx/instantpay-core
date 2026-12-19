package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.in.TransferQueryUseCase;
import com.instantpay.core.domain.exception.TransferNotFoundException;
import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.repository.TransferRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Consulta de transferências do usuário autenticado.
 *
 * <p>Escopo: o usuário só enxerga as transferências em que participa
 * (pagador ou recebedor). Transferências de terceiros retornam 404 — nunca
 * 403 — para não permitir enumeração de operações alheias.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class TransferQueryService implements TransferQueryUseCase {

    /**
     * Tamanho máximo de página, para evitar consultas excessivas.
     */
    private static final int MAX_PAGE_SIZE = 100;

    private final TransferRepository transferRepository;

    @Override
    @Transactional(readOnly = true)
    public TransferResponse findById(UUID transferId, UUID userId) {
        Transfer transfer = transferRepository.findByIdForParticipant(transferId, userId)
                .orElseThrow(() -> new TransferNotFoundException(transferId));
        return toResponse(transfer);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TransferResponse> list(UUID userId, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int offset = safePage * safeSize;

        List<TransferResponse> content = transferRepository.findByParticipant(userId, safeSize, offset)
                .stream()
                .map(this::toResponse)
                .toList();

        long total = transferRepository.countByParticipant(userId);
        int totalPages = safeSize == 0 ? 0 : (int) Math.ceil((double) total / safeSize);

        return new Page<>(content, safePage, safeSize, total, totalPages);
    }

    private TransferResponse toResponse(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getPayerWallet() != null ? transfer.getPayerWallet().getId() : null,
                transfer.getPayeeWallet() != null ? transfer.getPayeeWallet().getId() : null,
                transfer.getAmount(),
                transfer.getDescription(),
                transfer.getStatus(),
                transfer.getAntifraudTransactionId(),
                transfer.getAntifraudReason(),
                transfer.getAntifraudRiskScore(),
                transfer.getPayerBalanceAfter(),
                transfer.getPayeeBalanceAfter(),
                transfer.getCreatedAt(),
                transfer.getCompletedAt()
        );
    }
}
