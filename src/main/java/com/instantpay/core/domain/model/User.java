package com.instantpay.core.domain.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade de domínio User (Usuário).
 *
 * <p>Representa um usuário do sistema, seja pessoa física (COMMON) ou jurídica (MERCHANT).
 * Possui uma carteira (Wallet) associada automaticamente na criação.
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
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(name = "document", nullable = false, length = 14)
    private String document; // CPF (11 dígitos) ou CNPJ (14 dígitos) - apenas números

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private UserType type;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Relacionamento com Wallet (One-to-One)
    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @ToString.Exclude
    private Wallet wallet;

    // ==========================================
    // Getters e Setters explícitos
    // ==========================================

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getDocument() { return document; }
    public void setDocument(String document) { this.document = document; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public UserType getType() { return type; }
    public void setType(UserType type) { this.type = type; }

    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public Wallet getWallet() { return wallet; }
    public void setWallet(Wallet wallet) { this.wallet = wallet; }

    // ==========================================
    // Factory Methods
    // ==========================================

    /**
     * Cria um novo usuário COMMON (Pessoa Física).
     */
    public static User createCommonUser(String cpf, String email, String fullName, String passwordHash) {
        User user = new User();
        user.setDocument(cpf);
        user.setEmail(email.toLowerCase());
        user.setFullName(fullName);
        user.setPasswordHash(passwordHash);
        user.setType(UserType.COMMON);
        user.setActive(true);
        return user;
    }

    /**
     * Cria um novo usuário MERCHANT (Pessoa Jurídica/Lojista).
     */
    public static User createMerchantUser(String cnpj, String email, String fullName, String passwordHash) {
        User user = new User();
        user.setDocument(cnpj);
        user.setEmail(email.toLowerCase());
        user.setFullName(fullName);
        user.setPasswordHash(passwordHash);
        user.setType(UserType.MERCHANT);
        user.setActive(true);
        return user;
    }

    // ==========================================
    // Domain Methods
    // ==========================================

    /**
     * Verifica se o usuário pode enviar transferências.
     */
    public boolean canSendTransfers() {
        return active && type.canSendTransfers();
    }

    /**
     * Verifica se o usuário pode receber transferências.
     */
    public boolean canReceiveTransfers() {
        return active && type.canReceiveTransfers();
    }

    /**
     * Desativa o usuário (soft delete).
     */
    public void deactivate() {
        this.active = false;
    }

    /**
     * Atualiza o hash da senha.
     */
    public void updatePasswordHash(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    /**
     * Verifica se o documento é CPF (11 dígitos).
     */
    public boolean isCpf() {
        return document != null && document.length() == 11;
    }

    /**
     * Verifica se o documento é CNPJ (14 dígitos).
     */
    public boolean isCnpj() {
        return document != null && document.length() == 14;
    }
}