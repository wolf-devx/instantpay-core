package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.AuthSession;
import com.instantpay.core.domain.model.User;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository para AuthSession.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface AuthSessionRepository {

    AuthSession save(AuthSession session);

    Optional<AuthSession> findById(UUID id);

    List<AuthSession> findByUserIdAndActiveTrue(User user);

    List<AuthSession> findByUserIdAndActiveTrueOrderByLastUsedDesc(User user);

    long countByUserIdAndActiveTrue(User user);

    void deleteExpiredSessions(Instant now);

    void revokeAllUserSessions(User user, String reason);
}