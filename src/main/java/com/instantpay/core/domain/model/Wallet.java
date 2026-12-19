package com.instantpay.core.domain.model;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade de domínio Wallet (Carteira Digital).
 *
 * <p>Cada usuário possui exatamente uma carteira. O saldo é controlado com
 * versionamento otimista ({@code @Version} na entidade de infraestrutura) e
 * operações de débito/crédito <strong>devem</strong> usar lock pessimista
 * ({@code PESSIMISTIC_WRITE}) na camada de infraestrutura, para evitar
 * atualizações perdidas em operações concorrentes.
 *
 * <p>Classe de domínio pura: <strong>não</strong> possui anotações JPA. O
 * mapeamento para o banco fica em
 * {@code infrastructure.jpa.entity.WalletEntity}.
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
public class Wallet {

    @EqualsAndHashCode.Include
    private UUID id;

    @ToString.Exclude
    private User user;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = true, message = "Saldo não pode ser negativo")
    private BigDecimal balance = BigDecimal.ZERO;

    /**
     * Versão do registro (controle de concorrência otimista). Espelha a coluna
     * {@code version} gerenciada pela camada de infraestrutura.
     */
    private Long version = 0L;

    private Instant createdAt;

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
