package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.RefreshToken;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository para RefreshToken.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface RefreshTokenRepository {

    RefreshToken save(RefreshToken token);

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    Optional<RefreshToken> findById(UUID id);

    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    List<RefreshToken> findBySessionId(UUID sessionId);

    void deleteExpiredTokens(Instant now);

    void revokeAllSessionTokens(UUID sessionId, String reason);

    void revokeAllUserTokens(UUID userId, String reason);
}