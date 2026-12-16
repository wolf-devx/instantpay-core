package com.instantpay.core.presentation.dtos;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request DTO para transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record TransferRequest(
        @NotBlank(message = "Documento do recebedor (CPF/CNPJ) é obrigatório")
        @Pattern(regexp = "^\\d{11}$|^\\d{14}$", message = "Documento deve ser CPF (11 dígitos) ou CNPJ (14 dígitos) apenas números")
        String payeeDocument,

        @NotNull(message = "Valor da transferência é obrigatório")
        @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de transferência é R$ 0,01")
        BigDecimal amount,

        @Size(max = 500, message = "Descrição deve ter no máximo 500 caracteres")
        String description
) {}