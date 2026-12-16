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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;

/**
 * Implementação do caso de uso para login/autenticação.
 *
 * <p>Fluxo:
 * <ul>
 *   <li>Busca usuário por documento (CPF/CNPJ)</li>
 *   <li>Verifica se usuário está ativo</li>
 *   <li>Valida senha com BCrypt</li>
 *   <li>Gera tokens JWT (access + refresh)</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class LoginService implements LoginUseCase {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Override
    @Transactional(readOnly = true)
    public TokenResponse execute(LoginCommand command) {
        String document = command.document();
        String rawPassword = command.password();

        log.info("Login attempt for document: {}", document);

        User user = userRepository.findByDocument(document)
                .orElseThrow(() -> {
                    log.warn("Login failed - user not found: {}", document);
                    return new InvalidCredentialsException();
                });

        if (!user.getActive()) {
            log.warn("Login failed - user inactive: {}", document);
            throw new UserInactiveException();
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            log.warn("Login failed - invalid password for: {}", document);
            throw new InvalidCredentialsException();
        }

        // Create Authentication object for JwtTokenProvider
        UserDetails userDetails = org.springframework.security.core.userdetails.User
                .withUsername(user.getId().toString())
                .password(user.getPasswordHash())
                .authorities(Collections.emptyList())
                .build();

        Authentication authentication = new UsernamePasswordAuthenticationToken(
                userDetails, null, userDetails.getAuthorities());

        String accessToken = jwtTokenProvider.generateAccessToken(authentication);
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());
        Instant issuedAt = Instant.now();

        log.info("Login successful for user: {} (id: {})", user.getEmail(), user.getId());

        return new TokenResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtTokenProvider.getAccessTokenExpirySeconds(),
                issuedAt
        );
    }
}