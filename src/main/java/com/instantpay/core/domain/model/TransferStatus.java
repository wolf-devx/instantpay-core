package com.instantpay.core.domain.model;

/**
 * Estados possíveis de uma Transferência.
 *
 * <p>Máquina de estados:
 * <pre>
 * PENDING → AUTHORIZED → COMPLETED
 *              ↓
 *            FAILED
 * </pre>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public enum TransferStatus {
    /**
     * Transferência criada, aguardando autorização do antifraude.
     */
    PENDING("Pendente"),

    /**
     * Transferência autorizada pelo antifraude, aguardando processamento bancário.
     */
    AUTHORIZED("Autorizada"),

    /**
     * Transferência completada com sucesso (débito e crédito efetivados).
     */
    COMPLETED("Completada"),

    /**
     * Transferência falhou (saldo insuficiente, antifraude negou, erro técnico).
     */
    FAILED("Falhou");

    private final String description;

    TransferStatus(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    public boolean isFinalState() {
        return this == COMPLETED || this == FAILED;
    }

    public boolean isPending() {
        return this == PENDING;
    }

    public boolean isAuthorized() {
        return this == AUTHORIZED;
    }
}