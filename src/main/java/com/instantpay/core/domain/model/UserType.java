package com.instantpay.core.domain.model;

/**
 * Tipos de usuário do sistema InstantPay.
 *
 * <p>COMMON - Pessoa Física (CPF) - Pode enviar e receber transferências.
 * <p>MERCHANT - Pessoa Jurídica / Lojista (CNPJ) - Apenas recebe transferências.
 */
public enum UserType {
    COMMON("Pessoa Física"),
    MERCHANT("Lojista / Pessoa Jurídica");

    private final String description;

    UserType(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    public boolean canSendTransfers() {
        return this == COMMON;
    }

    public boolean canReceiveTransfers() {
        return true; // Ambos podem receber
    }
}