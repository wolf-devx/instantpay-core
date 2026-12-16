package com.instantpay.core.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Comando para transferência instantânea.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TransferCommand(
        @NotBlank(message = "Documento do recebedor (CPF/CNPJ) é obrigatório")
        @Size(min = 11, max = 14, message = "Documento deve ter 11 (CPF) ou 14 (CNPJ) dígitos")
        String payeeDocument,

        @NotNull(message = "Valor da transferência é obrigatório")
        @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de transferência é R$ 0,01")
        BigDecimal amount,

        @Size(max = 500, message = "Descrição deve ter no máximo 500 caracteres")
        String description
) {}