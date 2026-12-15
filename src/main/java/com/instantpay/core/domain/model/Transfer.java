package com.instantpay.core.domain.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade de domínio Transfer (Transferência).
 *
 * <p>Representa uma transferência instantânea entre duas carteiras.
 * Status seguem máquina de estados: PENDING -> AUTHORIZED -> COMPLETED | FAILED
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "transfers",
       indexes = {
           @Index(name = "idx_transfers_payer_wallet", columnList = "payer_wallet_id"),
           @Index(name = "idx_transfers_payee_wallet", columnList = "payee_wallet_id"),
           @Index(name = "idx_transfers_status", columnList = "status"),
           @Index(name = "idx_transfers_idempotency_key", columnList = "idempotency_key", unique = true),
           @Index(name = "idx_transfers_created_at", columnList = "created_at")
       })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder(toBuilder = true)
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Transfer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    @EqualsAndHashCode.Include
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payer_wallet_id", nullable = false,
                foreignKey = @ForeignKey(name = "fk_transfers_payer_wallet"))
    @ToString.Exclude
    private Wallet payerWallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payee_wallet_id", nullable = false,
                foreignKey = @ForeignKey(name = "fk_transfers_payee_wallet"))
    @ToString.Exclude
    private Wallet payeeWallet;

    @NotNull
    @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de transferência é R$ 0,01")
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 36)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private TransferStatus status = TransferStatus.PENDING;

    @Column(name = "antifraud_transaction_id", length = 36)
    private String antifraudTransactionId;

    @Column(name = "antifraud_reason", length = 100)
    private String antifraudReason;

    @Column(name = "antifraud_risk_score")
    private Integer antifraudRiskScore;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    // ==========================================
    // Factory Methods
    // ==========================================

    /**
     * Cria uma nova transferência pendente.
     */
    public static Transfer createPending(Wallet payerWallet, Wallet payeeWallet,
                                         BigDecimal amount, String description,
                                         String idempotencyKey) {
        return Transfer.builder()
                .payerWallet(payerWallet)
                .payeeWallet(payeeWallet)
                .amount(amount)
                .description(description)
                .idempotencyKey(idempotencyKey)
                .status(TransferStatus.PENDING)
                .build();
    }

    // ==========================================
    // Domain Methods (State Transitions)
    // ==========================================

    /**
     * Marca transferência como autorizada pelo antifraude.
     */
    public void markAuthorized(String antifraudTransactionId, String reason, Integer riskScore) {
        if (this.status != TransferStatus.PENDING) {
            throw new IllegalStateException("Transferência não está em status PENDING");
        }
        this.status = TransferStatus.AUTHORIZED;
        this.antifraudTransactionId = antifraudTransactionId;
        this.antifraudReason = reason;
        this.antifraudRiskScore = riskScore;
    }

    /**
     * Marca transferência como completada (débito/crédito efetivados).
     */
    public void markCompleted() {
        if (this.status != TransferStatus.AUTHORIZED) {
            throw new IllegalStateException("Transferência deve estar AUTHORIZED para ser completada");
        }
        this.status = TransferStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    /**
     * Marca transferência como falhada.
     */
    public void markFailed(String reason) {
        if (this.status == TransferStatus.COMPLETED) {
            throw new IllegalStateException("Transferência completada não pode ser marcada como falhada");
        }
        this.status = TransferStatus.FAILED;
        this.failureReason = reason;
        this.completedAt = Instant.now();
    }

    /**
     * Verifica se a transferência está em estado final.
     */
    public boolean isFinalState() {
        return status == TransferStatus.COMPLETED || status == TransferStatus.FAILED;
    }

    /**
     * Verifica se a transferência pode ser processada.
     */
    public boolean canBeProcessed() {
        return status == TransferStatus.PENDING || status == TransferStatus.AUTHORIZED;
    }
}