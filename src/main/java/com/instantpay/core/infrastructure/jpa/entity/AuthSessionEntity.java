package com.instantpay.core.infrastructure.jpa.entity;

import com.instantpay.core.domain.model.AuthSession;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity para AuthSession.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "auth_sessions",
       indexes = {
           @Index(name = "idx_auth_sessions_user_id", columnList = "user_id"),
           @Index(name = "idx_auth_sessions_revoked", columnList = "revoked_at"),
           @Index(name = "idx_auth_sessions_expires", columnList = "expires_at")
       })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AuthSessionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    @EqualsAndHashCode.Include
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private UserEntity user;

    @Column(name = "device_fingerprint", length = 255)
    private String deviceFingerprint;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_reason", length = 255)
    private String revokedReason;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public AuthSession toDomain() {
        AuthSession session = new AuthSession();
        session.setId(this.id);
        session.setUser(this.user != null ? this.user.toDomain() : null);
        session.setDeviceFingerprint(this.deviceFingerprint);
        session.setIpAddress(this.ipAddress);
        session.setUserAgent(this.userAgent);
        session.setActive(this.active);
        session.setRevokedAt(this.revokedAt);
        session.setRevokedReason(this.revokedReason);
        session.setLastUsedAt(this.lastUsedAt);
        session.setExpiresAt(this.expiresAt);
        session.setCreatedAt(this.createdAt);
        session.setUpdatedAt(this.updatedAt);
        return session;
    }

    public static AuthSessionEntity fromDomain(AuthSession session) {
        AuthSessionEntity entity = new AuthSessionEntity();
        entity.setId(session.getId());
        entity.setUser(session.getUser() != null ? UserEntity.fromDomain(session.getUser()) : null);
        entity.setDeviceFingerprint(session.getDeviceFingerprint());
        entity.setIpAddress(session.getIpAddress());
        entity.setUserAgent(session.getUserAgent());
        entity.setActive(session.getActive());
        entity.setRevokedAt(session.getRevokedAt());
        entity.setRevokedReason(session.getRevokedReason());
        entity.setLastUsedAt(session.getLastUsedAt());
        entity.setExpiresAt(session.getExpiresAt());
        entity.setCreatedAt(session.getCreatedAt());
        entity.setUpdatedAt(session.getUpdatedAt());
        return entity;
    }
}