package com.instantpay.core.presentation.controller;

import com.instantpay.core.application.port.in.CreateUserUseCase;
import com.instantpay.core.application.port.in.LoginUseCase;
import com.instantpay.core.application.dto.TokenResponse;
import com.instantpay.core.application.dto.UserResponse;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.presentation.dtos.CreateUserRequest;
import com.instantpay.core.presentation.dtos.LoginRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller para gerenciamento de usuários e autenticação.
 *
 * <p>Endpoints públicos:
 * - POST /api/v1/users - Cadastro de usuário
 * - POST /api/v1/auth/login - Login
 * - POST /api/v1/auth/refresh - Refresh token
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final CreateUserUseCase createUserUseCase;
    private final LoginUseCase loginUseCase;

    public UserController(CreateUserUseCase createUserUseCase, LoginUseCase loginUseCase) {
        this.createUserUseCase = createUserUseCase;
        this.loginUseCase = loginUseCase;
    }

    @PostMapping("/users")
    public ResponseEntity<com.instantpay.core.presentation.dtos.UserResponse> createUser(@Valid @RequestBody CreateUserRequest request,
                                                                                         HttpServletRequest httpRequest) {
        log.info("Creating user: {} (type: {})", request.email(), request.userType());

        var command = request.userType() == UserType.COMMON
                ? new CreateUserUseCase.CreateCommonUserCommand(
                request.document(), request.email(), request.fullName(), request.password())
                : new CreateUserUseCase.CreateMerchantUserCommand(
                request.document(), request.email(), request.fullName(), request.password());

        UserResponse appResponse = createUserUseCase.execute(command);
        log.info("User created successfully: {}", appResponse.id());

        // Convert application DTO to presentation DTO
        com.instantpay.core.presentation.dtos.UserResponse response = new com.instantpay.core.presentation.dtos.UserResponse(
                appResponse.id(),
                appResponse.document(),
                appResponse.email(),
                appResponse.fullName(),
                appResponse.type(),
                appResponse.active(),
                new com.instantpay.core.presentation.dtos.UserResponse.WalletInfo(appResponse.wallet().id(), appResponse.wallet().balance()),
                appResponse.createdAt()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/auth/login")
    public ResponseEntity<com.instantpay.core.presentation.dtos.TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        log.info("Login attempt for document: {}", request.document());

        var command = new com.instantpay.core.application.dto.LoginCommand(
                request.document(), request.password());

        TokenResponse appResponse = loginUseCase.execute(command);
        log.info("Login successful for document: {}", request.document());

        // Convert application DTO to presentation DTO
        com.instantpay.core.presentation.dtos.TokenResponse response = new com.instantpay.core.presentation.dtos.TokenResponse(
                appResponse.accessToken(),
                appResponse.refreshToken(),
                appResponse.tokenType(),
                appResponse.expiresIn(),
                appResponse.issuedAt()
        );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/auth/refresh")
    public ResponseEntity<com.instantpay.core.presentation.dtos.TokenResponse> refreshToken(@RequestHeader("Authorization") String authHeader) {
        log.debug("Token refresh requested");

        // TODO: Implementar refresh token (Fase 3)
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}