package com.instantpay.core.domain.model;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Sessão de autenticação do usuário.
 *
 * <p>Representa um "device session" — um login em um dispositivo/navegador específico.
 * Permite revogação granular (logout de um device) e limite de sessões concorrentes.
 *
 * <p>Classe de domínio pura: <strong>não</strong> possui anotações JPA. O
 * mapeamento para o banco fica em
 * {@code infrastructure.jpa.entity.AuthSessionEntity}.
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
public class AuthSession {

    @EqualsAndHashCode.Include
    private UUID id;

    @ToString.Exclude
    private User user;

    private String deviceFingerprint;

    private String ipAddress;

    private String userAgent;

    private Boolean active = true;

    private Instant revokedAt;

    private String revokedReason;

    private Instant lastUsedAt;

    private Instant expiresAt;

    private Instant createdAt;

    private Instant updatedAt;

    // ==========================================
    // Domain Methods
    // ==========================================

    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isValid() {
        return active && !isExpired() && !isRevoked();
    }

    public void revoke(String reason) {
        this.active = false;
        this.revokedAt = Instant.now();
        this.revokedReason = reason;
    }

    public void markUsed() {
        this.lastUsedAt = Instant.now();
    }

    public static AuthSession create(User user, String deviceFingerprint, String ipAddress,
                                     String userAgent, Instant expiresAt) {
        return AuthSession.builder()
                .user(user)
                .deviceFingerprint(deviceFingerprint)
                .ipAddress(ipAddress)
                .userAgent(userAgent)
                .active(true)
                .expiresAt(expiresAt)
                .build();
    }
}