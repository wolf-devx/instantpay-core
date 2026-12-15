package com.instantpay.core.presentation.controller;

import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.presentation.dtos.DepositRequest;
import com.instantpay.core.presentation.dtos.WalletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

/**
 * Controller para operações de carteira (requer autenticação).
 *
 * <p>Endpoints protegidos:
 * - POST /api/v1/wallets/deposit - Depósito
 * - GET  /api/v1/wallets/me - Consultar saldo
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/wallets")
@RequiredArgsConstructor
@Slf4j
public class WalletController {

    private final DepositUseCase depositUseCase;

    @PostMapping("/deposit")
    public ResponseEntity<WalletResponse> deposit(@Valid @RequestBody DepositRequest request,
                                                   @AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.info("Deposit requested for user: {} - amount: {}", userId, request.amount());

        var command = new com.instantpay.core.application.dto.DepositCommand(
                request.amount(), request.description());

        WalletResponse response = depositUseCase.execute(command, userId);
        log.info("Deposit completed for user: {} - new balance: {}", userId, response.balance());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<WalletResponse> getMyWallet(@AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Getting wallet for user: {}", userId);

        // TODO: Implementar consulta de saldo (Fase 3)
        return ResponseEntity.ok(new WalletResponse(null, null, null));
    }
}