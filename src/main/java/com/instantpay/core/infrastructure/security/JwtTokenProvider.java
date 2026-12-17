package com.instantpay.core.infrastructure.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Provedor de tokens JWT usando chaves RSA (RS256).
 *
 * <p>Carrega chaves privadas/públicas de arquivos PEM para assinatura e validação.
 * Chaves são carregadas lazy (na primeira utilização) para permitir geração automática
 * via AutoKeyGenerator em ambientes locais/docker.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final JwtProperties properties;

    private volatile PrivateKey privateKey;
    private volatile PublicKey publicKey;
    private volatile boolean keysLoaded = false;

    /**
     * Carrega as chaves RSA (lazy loading).
     */
    private synchronized void ensureKeysLoaded() {
        if (keysLoaded) {
            return;
        }
        try {
            // Carregar chave privada
            byte[] privateKeyBytes = Files.readAllBytes(properties.getPrivateKeyPath());
            String privateKeyPem = new String(privateKeyBytes)
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            PKCS8EncodedKeySpec privateKeySpec = new PKCS8EncodedKeySpec(Decoders.BASE64.decode(privateKeyPem));
            this.privateKey = KeyFactory.getInstance("RSA").generatePrivate(privateKeySpec);

            // Carregar chave pública
            byte[] publicKeyBytes = Files.readAllBytes(properties.getPublicKeyPath());
            String publicKeyPem = new String(publicKeyBytes)
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            X509EncodedKeySpec publicKeySpec = new X509EncodedKeySpec(Decoders.BASE64.decode(publicKeyPem));
            this.publicKey = KeyFactory.getInstance("RSA").generatePublic(publicKeySpec);

            this.keysLoaded = true;
            log.info("JWT Keys loaded successfully from: {} and {}",
                    properties.getPrivateKeyPath(), properties.getPublicKeyPath());
        } catch (Exception e) {
            log.error("Failed to load JWT keys", e);
            throw new IllegalStateException("Could not load JWT keys", e);
        }
    }

    private PrivateKey getPrivateKey() {
        ensureKeysLoaded();
        return privateKey;
    }

    private PublicKey getPublicKey() {
        ensureKeysLoaded();
        return publicKey;
    }

    /**
     * Gera token de acesso (access token).
     */
    public String generateAccessToken(Authentication authentication) {
        UserDetails userPrincipal = (UserDetails) authentication.getPrincipal();
        UUID userId = UUID.fromString(userPrincipal.getUsername());

        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(properties.getAccessTokenExpirationMinutes() * 60L);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "access")
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(getPrivateKey(), Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Gera token de refresh.
     */
    public String generateRefreshToken(UUID userId) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(properties.getRefreshTokenExpirationDays() * 24L * 60L * 60L);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "refresh")
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(getPrivateKey(), Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Valida token e retorna claims.
     */
    public Jws<Claims> validateToken(String token) {
        return Jwts.parser()
                .verifyWith(getPublicKey())
                .requireIssuer(properties.getIssuer())
                .requireAudience(properties.getAudience())
                .clockSkewSeconds(properties.getClockSkewSeconds())
                .build()
                .parseSignedClaims(token);
    }

    /**
     * Extrai ID do usuário do token.
     */
    public UUID getUserIdFromToken(String token) {
        Claims claims = validateToken(token).getPayload();
        return UUID.fromString(claims.getSubject());
    }

    /**
     * Extrai tipo do token (access/refresh).
     */
    public String getTokenType(String token) {
        Claims claims = validateToken(token).getPayload();
        return claims.get("type", String.class);
    }

    /**
     * Verifica se token é de acesso.
     */
    public boolean isAccessToken(String token) {
        return "access".equals(getTokenType(token));
    }

    /**
     * Verifica se token é de refresh.
     */
    public boolean isRefreshToken(String token) {
        return "refresh".equals(getTokenType(token));
    }

    /**
     * Verifica se token está expirado.
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = validateToken(token).getPayload();
            return claims.getExpiration().before(new Date());
        } catch (JwtException e) {
            return true;
        }
    }

    /**
     * Obtém tempo de expiração em segundos.
     */
    public long getAccessTokenExpirySeconds() {
        return properties.getAccessTokenExpirationMinutes() * 60L;
    }
}