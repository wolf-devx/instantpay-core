package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.RefreshToken;
import com.instantpay.core.domain.repository.RefreshTokenRepository;
import com.instantpay.core.infrastructure.jpa.entity.RefreshTokenEntity;
import com.instantpay.core.infrastructure.jpa.mapper.RefreshTokenMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação JPA do RefreshTokenRepository.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class RefreshTokenRepositoryImpl implements RefreshTokenRepository {

    private final RefreshTokenJpaRepository jpaRepository;
    private final RefreshTokenMapper mapper;

    @Override
    public RefreshToken save(RefreshToken token) {
        RefreshTokenEntity entity = RefreshTokenEntity.fromDomain(token);
        RefreshTokenEntity saved = jpaRepository.save(entity);
        return saved.toDomain();
    }

    @Override
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        return jpaRepository.findByTokenHash(tokenHash).map(RefreshTokenEntity::toDomain);
    }

    @Override
    public Optional<RefreshToken> findById(UUID id) {
        return jpaRepository.findById(id).map(RefreshTokenEntity::toDomain);
    }

    @Override
    public Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash) {
        return jpaRepository.findByTokenHashForUpdate(tokenHash).map(RefreshTokenEntity::toDomain);
    }

    @Override
    public List<RefreshToken> findBySessionId(UUID sessionId) {
        return jpaRepository.findBySessionId(sessionId).stream()
                .map(RefreshTokenEntity::toDomain)
                .toList();
    }

    @Override
    public void deleteExpiredTokens(Instant now) {
        jpaRepository.deleteExpiredTokens(now);
    }

    @Override
    public void revokeAllSessionTokens(UUID sessionId, String reason) {
        jpaRepository.revokeAllSessionTokens(sessionId, java.time.Instant.now(), reason);
    }

    @Override
    public void revokeAllUserTokens(UUID userId, String reason) {
        // Revoga em lote todos os tokens ativos do usuário (logout global,
        // troca de senha ou suspeita de comprometimento). A query nativa é
        // atômica e evita carregar os tokens na memória.
        jpaRepository.revokeAllUserTokens(userId, Instant.now(), reason);
    }
}