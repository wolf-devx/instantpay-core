package com.instantpay.core.presentation.controller;

import com.instantpay.core.application.port.in.TransferUseCase;
import com.instantpay.core.presentation.dtos.TransferRequest;
import com.instantpay.core.presentation.dtos.TransferResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller para transferências instantâneas (requer autenticação + idempotência).
 *
 * <p>Endpoints protegidos:
 * - POST /api/v1/transfers - Transferência instantânea
 *
 * <p>Headers obrigatórios:
 * - Authorization: Bearer <token>
 * - Idempotency-Key: <UUID>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
@Slf4j
public class TransferController {

    private final TransferUseCase transferUseCase;

    @PostMapping
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request,
                                                      @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                      @AuthenticationPrincipal UserDetails userDetails,
                                                      HttpServletRequest httpRequest) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        String correlationId = httpRequest.getHeader("X-Correlation-ID");

        log.info("Transfer requested - user: {}, payee: {}, amount: {}, idempotencyKey: {}, correlationId: {}",
                userId, request.payeeDocument(), request.amount(), idempotencyKey, correlationId);

        var command = new com.instantpay.core.application.dto.TransferCommand(
                request.payeeDocument(), request.amount(), request.description());

        TransferResponse response = transferUseCase.execute(command, idempotencyKey, userId);

        log.info("Transfer completed - transferId: {}, status: {}", response.transferId(), response.status());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{transferId}")
    public ResponseEntity<TransferResponse> getTransfer(@PathVariable UUID transferId,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Getting transfer: {} for user: {}", transferId, userId);

        // TODO: Implementar consulta de transferência (Fase 4)
        return ResponseEntity.notFound().build();
    }

    @GetMapping
    public ResponseEntity<PageResponse<TransferResponse>> listTransfers(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Listing transfers for user: {} - page: {}, size: {}", userId, page, size);

        // TODO: Implementar listagem de transferências (Fase 4)
        return ResponseEntity.ok(new PageResponse<>(List.of(), 0, 0, 0));
    }

    // Inner record for pagination
    record PageResponse<T>(List<T> content, int page, int size, long totalElements) {}
}