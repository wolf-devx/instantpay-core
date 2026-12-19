package com.instantpay.core.infrastructure.jpa.entity;

import com.instantpay.core.domain.model.RefreshToken;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA Entity para RefreshToken.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "refresh_tokens",
       indexes = {
           @Index(name = "idx_refresh_tokens_hash", columnList = "token_hash", unique = true),
           @Index(name = "idx_refresh_tokens_session", columnList = "session_id"),
           @Index(name = "idx_refresh_tokens_used", columnList = "used_at"),
           @Index(name = "idx_refresh_tokens_expires", columnList = "expires_at")
       })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class RefreshTokenEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    @EqualsAndHashCode.Include
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    @ToString.Exclude
    private AuthSessionEntity session;

    @Column(name = "token_hash", length = 64, nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_reason", length = 255)
    private String revokedReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replaced_by")
    @ToString.Exclude
    private RefreshTokenEntity replacedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public RefreshToken toDomain() {
        RefreshToken token = new RefreshToken();
        token.setId(this.id);
        token.setSession(this.session != null ? this.session.toDomain() : null);
        token.setTokenHash(this.tokenHash);
        token.setExpiresAt(this.expiresAt);
        token.setUsedAt(this.usedAt);
        token.setRevokedAt(this.revokedAt);
        token.setRevokedReason(this.revokedReason);
        token.setReplacedBy(this.replacedBy != null ? this.replacedBy.toDomain() : null);
        token.setCreatedAt(this.createdAt);
        return token;
    }

    public static RefreshTokenEntity fromDomain(RefreshToken token) {
        RefreshTokenEntity entity = new RefreshTokenEntity();
        entity.setId(token.getId());
        entity.setSession(token.getSession() != null ? AuthSessionEntity.fromDomain(token.getSession()) : null);
        entity.setTokenHash(token.getTokenHash());
        entity.setExpiresAt(token.getExpiresAt());
        entity.setUsedAt(token.getUsedAt());
        entity.setRevokedAt(token.getRevokedAt());
        entity.setRevokedReason(token.getRevokedReason());
        entity.setReplacedBy(token.getReplacedBy() != null ? fromDomain(token.getReplacedBy()) : null);
        entity.setCreatedAt(token.getCreatedAt());
        return entity;
    }
}