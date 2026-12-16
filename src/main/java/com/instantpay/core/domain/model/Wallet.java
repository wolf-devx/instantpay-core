package com.instantpay.core.domain.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade de domínio Wallet (Carteira Digital).
 *
 * <p>Cada usuário possui exatamente uma carteira. O saldo é controlado com
 * versionamento otimista (@Version) para prevenir race conditions em transferências
 * simultâneas. Operações de débito/crédito devem usar Pessimistic Locking
 * ({@link LockModeType#PESSIMISTIC_WRITE}) quando necessário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "wallets",
       indexes = {
           @Index(name = "idx_wallets_user_id", columnList = "user_id", unique = true)
       })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    @EqualsAndHashCode.Include
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true,
                foreignKey = @ForeignKey(name = "fk_wallets_user"))
    @ToString.Exclude
    private User user;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = true, message = "Saldo não pode ser negativo")
    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // ==========================================
    // Factory Methods
    // ==========================================

    /**
     * Cria uma nova carteira para o usuário com saldo zero.
     */
    public static Wallet createForUser(User user) {
        Wallet wallet = new Wallet();
        wallet.setUser(user);
        wallet.setBalance(BigDecimal.ZERO);
        return wallet;
    }

    // ==========================================
    // Domain Methods (Business Logic)
    // ==========================================

    /**
     * Credita valor na carteira.
     *
     * @param amount valor positivo a ser creditado
     * @throws IllegalArgumentException se amount for nulo ou negativo/zero
     */
    public void credit(BigDecimal amount) {
        validatePositiveAmount(amount, "credit");
        this.balance = this.balance.add(amount);
    }

    /**
     * Debita valor da carteira.
     *
     * @param amount valor positivo a ser debitado
     * @throws IllegalArgumentException se amount for nulo ou negativo/zero
     * @throws IllegalStateException se saldo insuficiente
     */
    public void debit(BigDecimal amount) {
        validatePositiveAmount(amount, "debit");
        if (this.balance.compareTo(amount) < 0) {
            throw new IllegalStateException(
                    String.format("Saldo insuficiente. Saldo atual: %s, Valor solicitado: %s",
                            this.balance, amount));
        }
        this.balance = this.balance.subtract(amount);
    }

    /**
     * Verifica se a carteira tem saldo suficiente para um valor.
     */
    public boolean hasSufficientBalance(BigDecimal amount) {
        return amount != null && this.balance.compareTo(amount) >= 0;
    }

    /**
     * Retorna o saldo atual formatado.
     */
    public String getFormattedBalance() {
        return String.format("%.2f", balance);
    }

    private void validatePositiveAmount(BigDecimal amount, String operation) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException(
                    String.format("Valor para %s deve ser positivo", operation));
        }
    }

    // ==========================================
    // Getters explícitos para compatibilidade
    // ==========================================

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}