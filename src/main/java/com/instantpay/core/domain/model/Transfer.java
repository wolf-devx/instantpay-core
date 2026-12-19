package com.instantpay.core.domain.model;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade de domínio Transfer (Transferência).
 *
 * <p>Representa uma transferência instantânea entre duas carteiras.
 * Status seguem máquina de estados: PENDING -> AUTHORIZED -> COMPLETED | FAILED
 *
 * <p>Classe de domínio pura: <strong>não</strong> possui anotações JPA. O
 * mapeamento para o banco fica em
 * {@code infrastructure.jpa.entity.TransferEntity}.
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
public class Transfer {

    /**
     * Limite do texto persistido em {@code failure_reason}
     * (coluna {@code VARCHAR(500)}).
     */
    public static final int MAX_FAILURE_REASON_LENGTH = 500;

    @EqualsAndHashCode.Include
    private UUID id;

    @ToString.Exclude
    private Wallet payerWallet;

    @ToString.Exclude
    private Wallet payeeWallet;

    @NotNull
    @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de transferência é R$ 0,01")
    private BigDecimal amount;

    private String description;

    private String idempotencyKey;

    private TransferStatus status = TransferStatus.PENDING;

    private String antifraudTransactionId;

    private String antifraudReason;

    private Integer antifraudRiskScore;

    /**
     * Texto legível da falha. Nunca contém payload bruto de terceiros:
     * truncate no limite da coluna para garantir que a persistência nunca
     * falhe por estouro de tamanho.
     */
    private String failureReason;

    /**
     * Código estruturado da falha (ex.: {@code ANTIFRAUD_REJECTED},
     * {@code ANTIFRAUD_TIMEOUT}, {@code ANTIFRAUD_UNAVAILABLE}).
     *
     * <p>Permite reconstruir o desfecho no replay de idempotência sem depender
     * de parsing do texto de {@link #failureReason}.
     */
    private String failureCode;

    /**
     * Saldo do pagador após a transferência.
     *
     * <p>Persistido para reconstruir exatamente a mesma resposta quando o cache
     * de idempotência expirar (fallback ao banco).
     */
    private BigDecimal payerBalanceAfter;

    /**
     * Saldo do recebedor após a transferência.
     */
    private BigDecimal payeeBalanceAfter;

    private Instant createdAt;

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
        Transfer transfer = new Transfer();
        transfer.setPayerWallet(payerWallet);
        transfer.setPayeeWallet(payeeWallet);
        transfer.setAmount(amount);
        transfer.setDescription(description);
        transfer.setIdempotencyKey(idempotencyKey);
        transfer.setStatus(TransferStatus.PENDING);
        return transfer;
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
     * Marca transferência como falhada, sem código estruturado.
     */
    public void markFailed(String reason) {
        markFailed(null, reason);
    }

    /**
     * Marca transferência como falhada com código estruturado.
     *
     * <p>O texto é truncado no limite da coluna: mesmo que uma dependência
     * externa devolva um payload extenso, a persistência da falha nunca falha
     * por estouro de tamanho.
     *
     * @param failureCode código estruturado da falha (pode ser {@code null})
     * @param reason      texto legível da falha
     */
    public void markFailed(String failureCode, String reason) {
        if (this.status == TransferStatus.COMPLETED) {
            throw new IllegalStateException("Transferência completada não pode ser marcada como falhada");
        }
        this.status = TransferStatus.FAILED;
        this.failureCode = failureCode;
        this.failureReason = truncate(reason);
        this.completedAt = Instant.now();
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_FAILURE_REASON_LENGTH
                ? value
                : value.substring(0, MAX_FAILURE_REASON_LENGTH);
    }

    // ==========================================
    // Getters explícitos
    // ==========================================

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Wallet getPayerWallet() { return payerWallet; }
    public void setPayerWallet(Wallet payerWallet) { this.payerWallet = payerWallet; }

    public Wallet getPayeeWallet() { return payeeWallet; }
    public void setPayeeWallet(Wallet payeeWallet) { this.payeeWallet = payeeWallet; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }

    public TransferStatus getStatus() { return status; }
    public void setStatus(TransferStatus status) { this.status = status; }

    public String getAntifraudTransactionId() { return antifraudTransactionId; }
    public void setAntifraudTransactionId(String antifraudTransactionId) { this.antifraudTransactionId = antifraudTransactionId; }

    public String getAntifraudReason() { return antifraudReason; }
    public void setAntifraudReason(String antifraudReason) { this.antifraudReason = antifraudReason; }

    public Integer getAntifraudRiskScore() { return antifraudRiskScore; }
    public void setAntifraudRiskScore(Integer antifraudRiskScore) { this.antifraudRiskScore = antifraudRiskScore; }

    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = truncate(failureReason); }

    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String failureCode) { this.failureCode = failureCode; }

    public BigDecimal getPayerBalanceAfter() { return payerBalanceAfter; }
    public void setPayerBalanceAfter(BigDecimal payerBalanceAfter) { this.payerBalanceAfter = payerBalanceAfter; }

    public BigDecimal getPayeeBalanceAfter() { return payeeBalanceAfter; }
    public void setPayeeBalanceAfter(BigDecimal payeeBalanceAfter) { this.payeeBalanceAfter = payeeBalanceAfter; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
