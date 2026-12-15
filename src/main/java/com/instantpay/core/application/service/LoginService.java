package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.LoginCommand;
import com.instantpay.core.application.dto.TokenResponse;
import com.instantpay.core.application.port.in.LoginUseCase;
import com.instantpay.core.domain.exception.InvalidCredentialsException;
import com.instantpay.core.domain.exception.UserInactiveException;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.repository.UserRepository;
import com.instantpay.core.infrastructure.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Implementação do caso de uso para login/autenticação.
 *
 * <p>Fluxo:
 * <ul>
 *   <li>Busca usuário por documento (CPF/CNPJ)</li>
 *   <li>Verifica se usuário está ativo</li>
 *   <li>Valida senha com BCrypt</li>
 *   <li>Gera Access Token (60 min) e Refresh Token (30 dias) JWT RS256</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LoginService implements LoginUseCase {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Override
    @Transactional(readOnly = true)
    public TokenResponse execute(LoginCommand command) {
        String document = command.document();

        log.info("Login attempt for document: {}", document);

        // Buscar usuário por documento
        Optional<User> userOpt = userRepository.findByDocument(document);

        if (userOpt.isEmpty()) {
            log.warn("User not found for document: {}", document);
            throw new InvalidCredentialsException();
        }

        User user = userOpt.get();

        // Verificar se usuário está ativo
        if (!user.getActive()) {
            log.warn("Inactive user attempted login: {}", document);
            throw new UserInactiveException();
        }

        // Validar senha
        if (!passwordEncoder.matches(command.password(), user.getPasswordHash())) {
            log.warn("Invalid password for document: {}", document);
            throw new InvalidCredentialsException();
        }

        // Gerar tokens
        String accessToken = jwtTokenProvider.generateAccessToken(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        user.getId().toString(), null, java.util.Collections.emptyList()
                )
        );

        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());

        log.info("Login successful for user: {} (type: {})", user.getId(), user.getType());

        return new TokenResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtTokenProvider.getAccessTokenExpirySeconds(),
                Instant.now()
        );
    }
}