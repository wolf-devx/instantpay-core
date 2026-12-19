package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.AuthSession;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.repository.AuthSessionRepository;
import com.instantpay.core.infrastructure.jpa.entity.AuthSessionEntity;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import com.instantpay.core.infrastructure.jpa.mapper.AuthSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação JPA do AuthSessionRepository.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class AuthSessionRepositoryImpl implements AuthSessionRepository {

    private final AuthSessionJpaRepository jpaRepository;
    private final AuthSessionMapper mapper;

    @Override
    public AuthSession save(AuthSession session) {
        AuthSessionEntity entity = AuthSessionEntity.fromDomain(session);
        AuthSessionEntity saved = jpaRepository.save(entity);
        return saved.toDomain();
    }

    @Override
    public Optional<AuthSession> findById(UUID id) {
        return jpaRepository.findById(id).map(AuthSessionEntity::toDomain);
    }

    @Override
    public List<AuthSession> findByUserIdAndActiveTrue(User user) {
        UserEntity userEntity = UserEntity.fromDomain(user);
        return jpaRepository.findByUserIdAndActiveTrue(userEntity).stream()
                .map(AuthSessionEntity::toDomain)
                .toList();
    }

    @Override
    public List<AuthSession> findByUserIdAndActiveTrueOrderByLastUsedDesc(User user) {
        UserEntity userEntity = UserEntity.fromDomain(user);
        return jpaRepository.findByUserIdAndActiveTrueOrderByLastUsedDesc(userEntity).stream()
                .map(AuthSessionEntity::toDomain)
                .toList();
    }

    @Override
    public long countByUserIdAndActiveTrue(User user) {
        UserEntity userEntity = UserEntity.fromDomain(user);
        return jpaRepository.countByUserIdAndActiveTrue(userEntity);
    }

    @Override
    public void deleteExpiredSessions(Instant now) {
        jpaRepository.deleteExpiredSessions(now);
    }

    @Override
    public void revokeAllUserSessions(User user, String reason) {
        UserEntity userEntity = UserEntity.fromDomain(user);
        // O motivo é passado via parâmetro na query nativa
        // Por simplicidade, buscamos e atualizamos (menos eficiente mas funcional)
        jpaRepository.findByUserIdAndActiveTrue(userEntity).forEach(entity -> {
            entity.setActive(false);
            entity.setRevokedAt(java.time.Instant.now());
            entity.setRevokedReason("revoked_all_sessions");
            jpaRepository.save(entity);
        });
    }
}