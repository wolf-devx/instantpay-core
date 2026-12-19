package com.instantpay.core.domain.model;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Refresh Token opaco (não-JWT).
 *
 * <p>Armazena apenas o hash SHA-256 do token (nunca o token em claro).
 * Suporta rotação com detecção de reuso e revogação em cascata.
 *
 * <p>Classe de domínio pura: <strong>não</strong> possui anotações JPA. O
 * mapeamento para o banco fica em
 * {@code infrastructure.jpa.entity.RefreshTokenEntity}.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class RefreshToken {

    @EqualsAndHashCode.Include
    private UUID id;

    @ToString.Exclude
    private AuthSession session;

    private String tokenHash;

    private Instant expiresAt;

    private Instant usedAt;

    private Instant revokedAt;

    private String revokedReason;

    @ToString.Exclude
    private RefreshToken replacedBy;

    private Instant createdAt;

    // ==========================================
    // Domain Methods
    // ==========================================

    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isValid() {
        return !isExpired() && !isUsed() && !isRevoked();
    }

    public void markUsed() {
        this.usedAt = Instant.now();
    }

    public void revoke(String reason) {
        this.revokedAt = Instant.now();
        this.revokedReason = reason;
    }

    public static RefreshToken create(AuthSession session, String tokenHash, Instant expiresAt) {
        return RefreshToken.builder()
                .session(session)
                .tokenHash(tokenHash)
                .expiresAt(expiresAt)
                .build();
    }

    public RefreshToken rotate(String newTokenHash, Instant newExpiresAt) {
        RefreshToken newToken = RefreshToken.builder()
                .session(this.session)
                .tokenHash(newTokenHash)
                .expiresAt(newExpiresAt)
                .replacedBy(this)
                .build();

        this.markUsed();
        return newToken;
    }
}