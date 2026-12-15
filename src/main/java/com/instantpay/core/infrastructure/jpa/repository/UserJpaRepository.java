package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static jakarta.persistence.LockModeType.PESSIMISTIC_WRITE;

/**
 * Spring Data JPA Repository para UserEntity.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
public interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByDocument(String document);

    Optional<UserEntity> findByEmail(String email);

    boolean existsByDocument(String document);

    boolean existsByEmail(String email);

    List<UserEntity> findByType(UserType type);

    @Lock(PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.document = :document")
    Optional<UserEntity> findByDocumentWithLock(@Param("document") String document);

    @Lock(PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.id = :id")
    Optional<UserEntity> findByIdWithLock(@Param("id") UUID id);
}