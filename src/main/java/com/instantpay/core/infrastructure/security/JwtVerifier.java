package com.instantpay.core.infrastructure.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Verificador centralizado de tokens JWT.
 *
 * <p>Responsável exclusivamente pela validação de tokens JWT.
 * A geração de tokens permanece no {@link JwtTokenProvider}.
 *
 * <p>Suporta rotação de chaves via {@link KeyStorePort} e validação estrita:
 * <ul>
 *   <li>Algoritmo obrigatório RS256 (inferido da chave RSA)</li>
 *   <li>Issuer e Audience obrigatórios</li>
 *   <li>Clock skew configurável</li>
 *   <li>Validação de claim 'type' (access/refresh)</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class JwtVerifier {

    private static final Logger log = LoggerFactory.getLogger(JwtVerifier.class);

    private final JwtProperties properties;
    private final KeyStorePort keyStore;

    private volatile PublicKey currentPublicKey;
    private volatile boolean keysLoaded = false;

    @PostConstruct
    public void init() {
        loadCurrentPublicKey();
    }

    private synchronized void loadCurrentPublicKey() {
        if (keysLoaded) {
            return;
        }
        try {
            List<KeyStorePort.PublicKeyEntry> publicKeys = keyStore.getActivePublicKeys();
            if (publicKeys.isEmpty()) {
                throw new IllegalStateException("No public keys available for JWT verification");
            }
            // Usar a primeira chave ativa (para rotação futura, usar kid)
            KeyStorePort.PublicKeyEntry entry = publicKeys.get(0);
            this.currentPublicKey = entry.key();
            this.keysLoaded = true;
            log.info("JWT verification key loaded (kid: {})", entry.kid());
        } catch (Exception e) {
            log.error("Failed to load JWT verification key", e);
            throw new IllegalStateException("Could not load JWT verification key", e);
        }
    }

    private PublicKey getCurrentPublicKey() {
        if (!keysLoaded) {
            loadCurrentPublicKey();
        }
        return currentPublicKey;
    }

    /**
     * Valida um access token e retorna os claims.
     *
     * @param token token JWT a ser validado
     * @return claims válidos do token
     * @throws JwtException se token inválido, expirado, com issuer/audience incorretos, ou type != "access"
     */
    public Jws<Claims> verifyAccessToken(String token) {
        Jws<Claims> jws = verifyToken(token);
        String type = jws.getPayload().get("type", String.class);
        if (!"access".equals(type)) {
            throw new JwtException("Token is not an access token (type=" + type + ")");
        }
        return jws;
    }

    /**
     * Valida um refresh token e retorna os claims.
     *
     * @param token token JWT a ser validado
     * @return claims válidos do token
     * @throws JwtException se token inválido, expirado, com issuer/audience incorretos, ou type != "refresh"
     */
    public Jws<Claims> verifyRefreshToken(String token) {
        Jws<Claims> jws = verifyToken(token);
        String type = jws.getPayload().get("type", String.class);
        if (!"refresh".equals(type)) {
            throw new JwtException("Token is not a refresh token (type=" + type + ")");
        }
        return jws;
    }

    /**
     * Valida token genérico (sem verificar claim 'type').
     *
     * @param token token JWT a ser validado
     * @return claims válidos do token
     * @throws JwtException se token inválido
     */
    public Jws<Claims> verifyToken(String token) {
        return Jwts.parser()
                .verifyWith(getCurrentPublicKey())
                .requireIssuer(properties.getIssuer())
                .requireAudience(properties.getAudience())
                .clockSkewSeconds(properties.getClockSkewSeconds())
                .build()
                .parseSignedClaims(token);
    }

    /**
     * Extrai ID do usuário (subject) do token.
     */
    public UUID getUserIdFromToken(String token) {
        Claims claims = verifyToken(token).getPayload();
        return UUID.fromString(claims.getSubject());
    }

    /**
     * Extrai JTI (ID único do token) do token.
     */
    public String getJtiFromToken(String token) {
        Claims claims = verifyToken(token).getPayload();
        return claims.getId();
    }

    /**
     * Extrai o tipo do token (access/refresh).
     */
    public String getTokenType(String token) {
        Claims claims = verifyToken(token).getPayload();
        return claims.get("type", String.class);
    }

    /**
     * Verifica se token é de acesso.
     */
    public boolean isAccessToken(String token) {
        try {
            return "access".equals(getTokenType(token));
        } catch (JwtException e) {
            return false;
        }
    }

    /**
     * Verifica se token é de refresh.
     */
    public boolean isRefreshToken(String token) {
        try {
            return "refresh".equals(getTokenType(token));
        } catch (JwtException e) {
            return false;
        }
    }

    /**
     * Verifica se token está expirado.
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = verifyToken(token).getPayload();
            return claims.getExpiration().before(new Date());
        } catch (JwtException e) {
            return true;
        }
    }

    /**
     * Obtém tempo restante de expiração em segundos.
     */
    public long getRemainingTtlSeconds(String token) {
        try {
            Claims claims = verifyToken(token).getPayload();
            long exp = claims.getExpiration().getTime();
            long now = System.currentTimeMillis();
            return Math.max(0, (exp - now) / 1000);
        } catch (JwtException e) {
            return 0;
        }
    }

    /**
     * Extrai o kid (Key ID) do header do token sem validar assinatura.
     * Usado para rotação de chaves.
     */
    public String extractKidUnsafe(String token) {
        return Jwts.parser()
                .build()
                .parseSignedClaims(token)
                .getHeader()
                .getKeyId();
    }
}