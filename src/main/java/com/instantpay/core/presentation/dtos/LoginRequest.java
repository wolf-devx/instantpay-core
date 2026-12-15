package com.instantpay.core.presentation.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Value;

/**
 * Request DTO para login.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class LoginRequest {

    @NotBlank(message = "Documento (CPF/CNPJ) é obrigatório")
    @Pattern(regexp = "^\\d{11}$|^\\d{14}$", message = "Documento deve ser CPF (11 dígitos) ou CNPJ (14 dígitos) apenas números")
    String document;

    @NotBlank(message = "Senha é obrigatória")
    String password;
}