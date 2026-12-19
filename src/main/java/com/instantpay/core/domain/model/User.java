package com.instantpay.core.domain.model;

import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Entidade de domínio User (Usuário).
 *
 * <p>Representa um usuário do sistema, seja pessoa física (COMMON) ou jurídica
 * (MERCHANT). Possui uma carteira (Wallet) associada automaticamente na criação.
 *
 * <p>Classe de domínio pura: <strong>não</strong> possui anotações JPA. O
 * mapeamento para o banco fica em
 * {@code infrastructure.jpa.entity.UserEntity}, e a conversão entre as duas
 * representações é feita por {@code UserMapper}. Isso garante que o domínio
 * nunca seja administrado pelo Hibernate e evita mapeamentos duplicados para a
 * mesma tabela.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class User {

    @EqualsAndHashCode.Include
    private UUID id;

    private String document; // CPF (11 dígitos) ou CNPJ (14 dígitos) - apenas números

    private String email;

    private String fullName;

    @ToString.Exclude
    private String passwordHash;

    private UserType type;

    /**
     * Papel administrativo do usuário. Separa Concerns de negócio
     * ({@link UserType}) de operação ({@link UserRole}).
     */
    private UserRole role = UserRole.USER;

    private Boolean active = true;

    private Instant createdAt;

    private Instant updatedAt;

    /**
     * Carteira do usuário (relacionamento 1:1).
     */
    @ToString.Exclude
    private Wallet wallet;

    /**
     * Sessões de autenticação do usuário.
     */
    @ToString.Exclude
    private List<AuthSession> authSessions = new ArrayList<>();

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

    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }

    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public Wallet getWallet() { return wallet; }
    public void setWallet(Wallet wallet) { this.wallet = wallet; }

    public List<AuthSession> getAuthSessions() { return authSessions; }
    public void setAuthSessions(List<AuthSession> authSessions) { this.authSessions = authSessions; }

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
        user.setRole(UserRole.USER);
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
        user.setRole(UserRole.USER);
        user.setActive(true);
        return user;
    }

    // ==========================================
    // Domain Methods
    // ==========================================

    /**
     * Desativa o usuário (soft delete).
     */
    public void deactivate() {
        this.active = false;
    }

    /**
     * Verifica se o usuário possui papel administrativo.
     */
    public boolean isAdmin() {
        return this.role == UserRole.ADMIN;
    }

    /**
     * Promove o usuário ao papel administrativo.
     */
    public void grantAdminRole() {
        this.role = UserRole.ADMIN;
    }
}
