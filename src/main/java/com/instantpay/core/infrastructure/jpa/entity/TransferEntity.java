package com.instantpay.core.infrastructure.jpa.entity;

import com.instantpay.core.domain.model.TransferStatus;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade JPA para Transfer (mapeamento para tabela transfers).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "transfers",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_transfers_payer_idempotency",
                   columnNames = {"payer_wallet_id", "idempotency_key"})
       },
       indexes = {
           @Index(name = "idx_transfers_payer_wallet", columnList = "payer_wallet_id"),
           @Index(name = "idx_transfers_payee_wallet", columnList = "payee_wallet_id"),
           @Index(name = "idx_transfers_status", columnList = "status"),
           @Index(name = "idx_transfers_idempotency_key", columnList = "idempotency_key"),
           @Index(name = "idx_transfers_created_at", columnList = "created_at")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TransferEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payer_wallet_id", nullable = false,
                foreignKey = @ForeignKey(name = "fk_transfers_payer_wallet"))
    private WalletEntity payerWallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payee_wallet_id", nullable = false,
                foreignKey = @ForeignKey(name = "fk_transfers_payee_wallet"))
    private WalletEntity payeeWallet;

    @NotNull
    @DecimalMin(value = "0.01", inclusive = true)
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "description", length = 500)
    private String description;

    /**
     * Chave de idempotência da operação. A unicidade é composite
     * ({@code payer_wallet_id + idempotency_key}): a chave pertence ao par
     * (pagador, operação).
     */
    @Column(name = "idempotency_key", nullable = false, length = 36)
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

    /**
     * Código estruturado da falha, usado para reconstruir o desfecho no
     * replay de idempotência sem depender do texto de {@code failure_reason}.
     */
    @Column(name = "failure_code", length = 50)
    private String failureCode;

    @Column(name = "payer_balance_after", precision = 19, scale = 2)
    private BigDecimal payerBalanceAfter;

    @Column(name = "payee_balance_after", precision = 19, scale = 2)
    private BigDecimal payeeBalanceAfter;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}