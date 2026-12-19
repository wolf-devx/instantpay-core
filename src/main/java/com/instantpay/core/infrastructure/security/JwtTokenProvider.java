package com.instantpay.core.infrastructure.security;

import io.jsonwebtoken.*;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.security.PrivateKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Gerador de tokens JWT usando chaves RSA (RS256).
 *
 * <p>Responsável exclusivamente pela geração de tokens JWT.
 * A validação de tokens é delegada ao {@link JwtVerifier}.
 *
 * <p>Carrega chave privada de arquivo PEM para assinatura.
 * Chave é carregada lazy (na primeira utilização).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final JwtProperties properties;
    private final KeyStorePort keyStore;

    private volatile PrivateKey privateKey;
    private volatile boolean keysLoaded = false;

    /**
     * Carrega a chave RSA privada (lazy loading).
     */
    private synchronized void ensureKeysLoaded() {
        if (keysLoaded) {
            return;
        }
        try {
            KeyStorePort.PrivateKeyEntry entry = keyStore.getActivePrivateKey();
            this.privateKey = entry.key();
            this.keysLoaded = true;
            log.info("JWT signing key loaded (kid: {})", entry.kid());
        } catch (Exception e) {
            log.error("Failed to load JWT signing key", e);
            throw new IllegalStateException("Could not load JWT signing key", e);
        }
    }

    private PrivateKey getPrivateKey() {
        if (!keysLoaded) {
            ensureKeysLoaded();
        }
        return privateKey;
    }

    /**
     * Gera token de acesso (access token).
     */
    public String generateAccessToken(Authentication authentication) {
        UserDetails userPrincipal = (UserDetails) authentication.getPrincipal();
        UUID userId = UUID.fromString(userPrincipal.getUsername());

        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(properties.getAccessTokenExpirationMinutes() * 60L);

        String kid = keyStore.getActivePrivateKey().kid();

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "access")
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .header().keyId(kid).and()
                .signWith(getPrivateKey(), Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Gera token de refresh.
     */
    public String generateRefreshToken(UUID userId) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(properties.getRefreshTokenExpirationDays() * 24L * 60L * 60L);

        String kid = keyStore.getActivePrivateKey().kid();

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "refresh")
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .header().keyId(kid).and()
                .signWith(getPrivateKey(), Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Obtém tempo de expiração em segundos.
     */
    public long getAccessTokenExpirySeconds() {
        return properties.getAccessTokenExpirationMinutes() * 60L;
    }
}