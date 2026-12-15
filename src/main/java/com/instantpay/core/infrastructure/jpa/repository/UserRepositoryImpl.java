package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.repository.UserRepository;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import com.instantpay.core.infrastructure.jpa.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação do UserRepository usando Spring Data JPA.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class UserRepositoryImpl implements UserRepository {

    private final UserJpaRepository jpaRepository;
    private final UserMapper mapper;

    @Override
    public User save(User user) {
        UserEntity entity = mapper.toEntity(user);
        UserEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<User> findById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findByDocument(String document) {
        return jpaRepository.findByDocument(document).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jpaRepository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    public boolean existsByDocument(String document) {
        return jpaRepository.existsByDocument(document);
    }

    @Override
    public boolean existsByEmail(String email) {
        return jpaRepository.existsByEmail(email);
    }

    @Override
    public Optional<User> findByDocumentWithLock(String document) {
        return jpaRepository.findByDocumentWithLock(document).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findByIdWithLock(UUID id) {
        return jpaRepository.findByIdWithLock(id).map(mapper::toDomain);
    }

    @Override
    public List<User> findByType(UserType type) {
        return jpaRepository.findByType(type).stream()
                .map(mapper::toDomain)
                .toList();
    }
}