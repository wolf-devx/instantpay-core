package com.instantpay.core.presentation.dtos;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Value;

import java.math.BigDecimal;

/**
 * Request DTO para depósito.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class DepositRequest {

    @NotNull(message = "Valor do depósito é obrigatório")
    @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de depósito é R$ 0,01")
    BigDecimal amount;

    @Size(max = 500, message = "Descrição deve ter no máximo 500 caracteres")
    String description;
}