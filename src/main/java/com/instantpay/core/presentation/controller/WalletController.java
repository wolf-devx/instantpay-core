package com.instantpay.core.presentation.controller;

import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.application.port.in.GetWalletUseCase;
import com.instantpay.core.presentation.dtos.DepositRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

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
public class WalletController {

    private static final Logger log = LoggerFactory.getLogger(WalletController.class);

    private final DepositUseCase depositUseCase;
    private final GetWalletUseCase getWalletUseCase;

    public WalletController(DepositUseCase depositUseCase, GetWalletUseCase getWalletUseCase) {
        this.depositUseCase = depositUseCase;
        this.getWalletUseCase = getWalletUseCase;
    }

    @PostMapping("/deposit")
    public ResponseEntity<com.instantpay.core.presentation.dtos.WalletResponse> deposit(@Valid @RequestBody DepositRequest request,
                                                                                        @AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.info("Deposit requested for user: {} - amount: {}", userId, request.amount());

        var command = new com.instantpay.core.application.dto.DepositCommand(
                request.amount(), request.description());

        WalletResponse appResponse = depositUseCase.execute(command, userId);
        log.info("Deposit completed for user: {} - new balance: {}", userId, appResponse.balance());

        // Convert application DTO to presentation DTO
        com.instantpay.core.presentation.dtos.WalletResponse response = new com.instantpay.core.presentation.dtos.WalletResponse(
                appResponse.walletId(),
                appResponse.balance(),
                appResponse.previousBalance(),
                appResponse.version()
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<com.instantpay.core.presentation.dtos.WalletResponse> getMyWallet(@AuthenticationPrincipal UserDetails userDetails) {
        UUID userId = UUID.fromString(userDetails.getUsername());
        log.debug("Getting wallet for user: {}", userId);

        WalletResponse appResponse = getWalletUseCase.execute(userId);

        // Convert application DTO to presentation DTO
        com.instantpay.core.presentation.dtos.WalletResponse response = new com.instantpay.core.presentation.dtos.WalletResponse(
                appResponse.walletId(),
                appResponse.balance(),
                appResponse.previousBalance(),
                appResponse.version()
        );

        return ResponseEntity.ok(response);
    }
}