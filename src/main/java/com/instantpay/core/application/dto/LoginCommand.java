package com.instantpay.core.application.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Comando para login de usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record LoginCommand(
        @NotBlank(message = "Documento (CPF/CNPJ) é obrigatório")
        String document,

        @NotBlank(message = "Senha é obrigatória")
        String password
) {}