package com.instantpay.core.presentation.controller;

import com.instantpay.core.application.dto.TransferCommand;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.in.TransferQueryUseCase;
import com.instantpay.core.application.port.in.TransferUseCase;
import com.instantpay.core.domain.exception.InvalidIdempotencyKeyException;
import com.instantpay.core.presentation.dtos.TransferRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Controller para transferências instantâneas (requer autenticação + idempotência).
 *
 * <p>Endpoints protegidos:
 * - POST /api/v1/transfers - Transferência instantânea
 * - GET  /api/v1/transfers/{transferId} - Detalhar transferência
 * - GET  /api/v1/transfers - Listar transferências do usuário
 *
 * <p>Headers obrigatórios para POST:
 * - Authorization: Bearer <token>
 * - Idempotency-Key: <UUID> (formato UUID v4 ou alfanumérico 8-36 chars)
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private static final Logger log = LoggerFactory.getLogger(TransferController.class);

    /**
     * Padrão aceito para a Idempotency-Key: UUID v4 ou alfanumérico com hífen/
     * underscore, 8 a 36 caracteres. Chaves vazias ou fora do padrão são
     * rejeitadas com 400 antes de chegar ao caso de uso.
     */
    private static final Pattern IDEMPOTENCY_KEY_PATTERN =
            Pattern.compile("^[A-Za-z0-9_-]{8,36}$|^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$");

    private final TransferUseCase transferUseCase;
    private final TransferQueryUseCase transferQueryUseCase;

    public TransferController(TransferUseCase transferUseCase, TransferQueryUseCase transferQueryUseCase) {
        this.transferUseCase = transferUseCase;
        this.transferQueryUseCase = transferQueryUseCase;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request,
                                                      @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                      @AuthenticationPrincipal UserDetails userDetails,
                                                      HttpServletRequest httpRequest) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        String correlationId = httpRequest.getHeader("X-Correlation-ID");

        // Validação de formato do header Idempotency-Key.
        // Sem isso, o banco de dados seria o único validador e uma chave
        // longa demais produziria 409 enganoso ("violação de integridade")
        // em vez de 400 com causa clara.
        if (idempotencyKey == null || idempotencyKey.isBlank() || !IDEMPOTENCY_KEY_PATTERN.matcher(idempotencyKey).matches()) {
            throw new InvalidIdempotencyKeyException(
                    "Idempotency-Key é obrigatória e deve ser um UUID v4 ou string alfanumérica (8-36 caracteres)");
        }

        log.info("Transfer requested - user: {}, payee: {}, amount: {}, idempotencyKey: {}, correlationId: {}",
                userId, request.payeeDocument(), request.amount(), idempotencyKey, correlationId);

        var command = new TransferCommand(
                request.payeeDocument(), request.amount(), request.description());

        TransferResponse appResponse = transferUseCase.execute(command, idempotencyKey, userId);

        log.info("Transfer completed - transferId: {}, status: {}", appResponse.transferId(), appResponse.status());

        TransferResponse response = new TransferResponse(
                appResponse.transferId(),
                appResponse.payerWalletId(),
                appResponse.payeeWalletId(),
                appResponse.amount(),
                appResponse.description(),
                appResponse.status(),
                appResponse.antifraudTransactionId(),
                appResponse.antifraudReason(),
                appResponse.antifraudRiskScore(),
                appResponse.payerNewBalance(),
                appResponse.payeeNewBalance(),
                appResponse.createdAt(),
                appResponse.completedAt()
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{transferId}")
    public ResponseEntity<TransferResponse> getTransfer(@PathVariable UUID transferId,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Getting transfer: {} for user: {}", transferId, userId);

        TransferResponse response = transferQueryUseCase.findById(transferId, userId);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<PageResponse<TransferResponse>> listTransfers(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Listing transfers for user: {} - page: {}, size: {}", userId, page, size);

        var appPage = transferQueryUseCase.list(userId, page, size);
        PageResponse<TransferResponse> response = new PageResponse<>(
                appPage.content(),
                appPage.page(),
                appPage.size(),
                appPage.totalElements(),
                appPage.totalPages()
        );
        return ResponseEntity.ok(response);
    }

    /**
     * Response DTO para paginação.
     */
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {}
}