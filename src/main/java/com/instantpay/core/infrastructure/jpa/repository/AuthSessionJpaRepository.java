package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.infrastructure.jpa.entity.AuthSessionEntity;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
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
 * Spring Data JPA Repository para AuthSessionEntity.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
public interface AuthSessionJpaRepository extends JpaRepository<AuthSessionEntity, UUID> {

    List<AuthSessionEntity> findByUserIdAndActiveTrue(UserEntity user);

    @Query("SELECT s FROM AuthSessionEntity s WHERE s.user = :user AND s.active = true ORDER BY s.lastUsedAt DESC")
    List<AuthSessionEntity> findByUserIdAndActiveTrueOrderByLastUsedDesc(@Param("user") UserEntity user);

    long countByUserIdAndActiveTrue(@Param("user") UserEntity user);

    @Modifying
    @Query("UPDATE AuthSessionEntity s SET s.active = false, s.revokedAt = :now, s.revokedReason = :reason WHERE s.user = :user AND s.active = true")
    void revokeAllUserSessions(@Param("user") UserEntity user, @Param("now") Instant now, @Param("reason") String reason);

    @Modifying
    @Query("DELETE FROM AuthSessionEntity s WHERE s.expiresAt < :now")
    void deleteExpiredSessions(@Param("now") Instant now);

    @Lock(PESSIMISTIC_WRITE)
    @Query("SELECT s FROM AuthSessionEntity s WHERE s.id = :id")
    Optional<AuthSessionEntity> findByIdWithLock(@Param("id") UUID id);
}