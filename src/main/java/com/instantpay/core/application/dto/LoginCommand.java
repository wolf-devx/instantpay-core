package com.instantpay.core.application.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Value;

/**
 * Comando para login de usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
public class LoginCommand {

    @NotBlank(message = "Documento (CPF/CNPJ) é obrigatório")
    String document;

    @NotBlank(message = "Senha é obrigatória")
    String password;
}