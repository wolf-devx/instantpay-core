package com.instantpay.core.infrastructure.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("unit-test")
@TestPropertySource(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
    "spring.datasource.driver-class-name=org.h2.Driver"
})
@Import(TestKeyStoreConfig.class)
class JwtVerifierTest {

    @Autowired
    private JwtVerifier jwtVerifier;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private TestKeyStoreConfig testKeyStoreConfig;

    private PrivateKey testPrivateKey;
    private PublicKey testPublicKey;
    private String testIssuer = "instantpay-core";
    private String testAudience = "instantpay-client";

    @BeforeEach
    void setUp() {
        // Obter as chaves do TestKeyStoreConfig para garantir consistência
        KeyStorePort.PrivateKeyEntry privateKeyEntry = testKeyStoreConfig.keyStorePort().getActivePrivateKey();
        testPrivateKey = privateKeyEntry.key();
        testPublicKey = testKeyStoreConfig.keyStorePort().getActivePublicKeys().get(0).key();
    }

    @Nested
    @DisplayName("Validação de Access Token")
    class AccessTokenValidation {

        @Test
        @DisplayName("Deve aceitar access token válido")
        void shouldAcceptValidAccessToken() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            Jws<Claims> result = jwtVerifier.verifyAccessToken(token);

            assertThat(result).isNotNull();
            assertThat(result.getPayload().getSubject()).isNotNull();
            assertThat(result.getPayload().get("type")).isEqualTo("access");
            assertThat(result.getPayload().getIssuer()).isEqualTo(testIssuer);
            assertThat(result.getPayload().getAudience()).contains(testAudience);
        }

        @Test
        @DisplayName("Deve rejeitar token com alg=none")
        void shouldRejectAlgNone() {
            String token = createTokenWithAlgNone(testPublicKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("Deve rejeitar token HS256 assinado com chave pública")
        void shouldRejectHs256WithPublicKey() {
            String token = createHs256TokenWithPublicKey(testPublicKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("Deve rejeitar token com issuer incorreto")
        void shouldRejectWrongIssuer() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), "wrong-issuer", testAudience, 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("Deve rejeitar token com audience incorreto")
        void shouldRejectWrongAudience() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, "wrong-audience", 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(JwtException.class);
        }

        @Test
        @DisplayName("Deve aceitar token expirado há 30 segundos (dentro do clock skew de 60s)")
        void shouldAcceptTokenExpiredWithinClockSkew() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, -30);

            assertThatCode(() -> jwtVerifier.verifyAccessToken(token))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Deve rejeitar token expirado há 120 segundos (fora do clock skew de 60s)")
        void shouldRejectTokenExpiredOutsideClockSkew() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, -120);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(ExpiredJwtException.class);
        }

        @Test
        @DisplayName("Deve rejeitar token com type=refresh")
        void shouldRejectRefreshTokenAsAccess() {
            String token = createRefreshToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyAccessToken(token))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Nested
    @DisplayName("Validação de Refresh Token")
    class RefreshTokenValidation {

        @Test
        @DisplayName("Deve aceitar refresh token válido")
        void shouldAcceptValidRefreshToken() {
            String token = createRefreshToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            Jws<Claims> result = jwtVerifier.verifyRefreshToken(token);

            assertThat(result).isNotNull();
            assertThat(result.getPayload().get("type")).isEqualTo("refresh");
        }

        @Test
        @DisplayName("Deve rejeitar access token como refresh")
        void shouldRejectAccessTokenAsRefresh() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            assertThatThrownBy(() -> jwtVerifier.verifyRefreshToken(token))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Nested
    @DisplayName("Extração de Claims")
    class ClaimsExtraction {

        @Test
        @DisplayName("Deve extrair userId (subject) do token")
        void shouldExtractUserId() {
            UUID userId = UUID.randomUUID();
            String token = createAccessToken(testPrivateKey, userId, testIssuer, testAudience, 3600);

            UUID extracted = jwtVerifier.getUserIdFromToken(token);

            assertThat(extracted).isEqualTo(userId);
        }

        @Test
        @DisplayName("Deve extrair jti do token")
        void shouldExtractJti() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            String jti = jwtVerifier.getJtiFromToken(token);

            assertThat(jti).isNotNull();
            assertThat(jti).isNotBlank();
        }

        @Test
        @DisplayName("Deve extrair tempo restante de expiração")
        void shouldExtractRemainingTtl() {
            String token = createAccessToken(testPrivateKey, UUID.randomUUID(), testIssuer, testAudience, 3600);

            long ttl = jwtVerifier.getRemainingTtlSeconds(token);

            assertThat(ttl).isBetween(3500L, 3600L);
        }
    }

    // Helper methods para criar tokens de teste
    private String createAccessToken(PrivateKey privateKey, UUID userId, String issuer, String audience, long expirySeconds) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(expirySeconds);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "access")
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    private String createRefreshToken(PrivateKey privateKey, UUID userId, String issuer, String audience, long expirySeconds) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(expirySeconds);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "refresh")
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    private String createTokenWithAlgNone(PublicKey publicKey, UUID userId, String issuer, String audience, long expirySeconds) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(expirySeconds);

        // Token sem assinatura (alg=none)
        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "access")
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .compact(); // Sem signWith = alg=none
    }

    private String createHs256TokenWithPublicKey(PublicKey publicKey, UUID userId, String issuer, String audience, long expirySeconds) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(expirySeconds);

        // Usar a chave pública como segredo HMAC (ataque de confusão de algoritmo)
        byte[] publicKeyBytes = publicKey.getEncoded();
        var secretKey = Keys.hmacShaKeyFor(publicKeyBytes);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", "access")
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }
}