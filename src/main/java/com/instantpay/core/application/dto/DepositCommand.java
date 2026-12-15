package com.instantpay.core.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Value;

import java.math.BigDecimal;

/**
 * Comando para depósito em carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class DepositCommand {

    @NotNull(message = "Valor do depósito é obrigatório")
    @DecimalMin(value = "0.01", inclusive = true, message = "Valor mínimo de depósito é R$ 0,01")
    BigDecimal amount;

    String description;
}