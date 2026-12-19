package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.infrastructure.jpa.entity.RefreshTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static jakarta.persistence.LockModeType.PESSIMISTIC_WRITE;

/**
 * Spring Data JPA Repository para RefreshTokenEntity.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Lock(PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshTokenEntity r WHERE r.tokenHash = :hash")
    Optional<RefreshTokenEntity> findByTokenHashForUpdate(@Param("hash") String tokenHash);

    List<RefreshTokenEntity> findBySessionId(UUID sessionId);

    @Modifying
    @Query("DELETE FROM RefreshTokenEntity r WHERE r.expiresAt < :now")
    void deleteExpiredTokens(@Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now, r.revokedReason = :reason WHERE r.session.id = :sessionId AND r.revokedAt IS NULL")
    void revokeAllSessionTokens(@Param("sessionId") UUID sessionId, @Param("now") Instant now, @Param("reason") String reason);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now, r.revokedReason = :reason WHERE r.session.user.id = :userId AND r.revokedAt IS NULL")
    void revokeAllUserTokens(@Param("userId") UUID userId, @Param("now") Instant now, @Param("reason") String reason);

    @Lock(PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshTokenEntity r WHERE r.id = :id")
    Optional<RefreshTokenEntity> findByIdWithLock(@Param("id") UUID id);
}