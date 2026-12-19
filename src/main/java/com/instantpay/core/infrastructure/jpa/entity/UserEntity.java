package com.instantpay.core.infrastructure.jpa.entity;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserRole;
import com.instantpay.core.domain.model.UserType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidade JPA para User (mapeamento para tabela users).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "users",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_users_document", columnNames = "document"),
           @UniqueConstraint(name = "uk_users_email", columnNames = "email")
       },
       indexes = {
           @Index(name = "idx_users_document", columnList = "document"),
           @Index(name = "idx_users_email", columnList = "email"),
           @Index(name = "idx_users_type", columnList = "type")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "document", nullable = false, length = 14)
    private String document;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private UserType type;

    /**
     * Papel administrativo do usuário. Independente do {@link UserType}, que
     * descreve o tipo de cliente (pessoa física ou lojista).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    @Builder.Default
    private UserRole role = UserRole.USER;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private Boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private WalletEntity wallet;

    public User toDomain() {
        User user = new User();
        user.setId(this.id);
        user.setDocument(this.document);
        user.setEmail(this.email);
        user.setFullName(this.fullName);
        user.setPasswordHash(this.passwordHash);
        user.setType(this.type);
        user.setRole(this.role);
        user.setActive(this.active);
        user.setCreatedAt(this.createdAt);
        user.setUpdatedAt(this.updatedAt);
        return user;
    }

    public static UserEntity fromDomain(User user) {
        UserEntity entity = new UserEntity();
        entity.setId(user.getId());
        entity.setDocument(user.getDocument());
        entity.setEmail(user.getEmail());
        entity.setFullName(user.getFullName());
        entity.setPasswordHash(user.getPasswordHash());
        entity.setType(user.getType());
        entity.setRole(user.getRole());
        entity.setActive(user.getActive());
        entity.setCreatedAt(user.getCreatedAt());
        entity.setUpdatedAt(user.getUpdatedAt());
        return entity;
    }
}