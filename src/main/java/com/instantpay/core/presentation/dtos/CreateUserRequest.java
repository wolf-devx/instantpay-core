package com.instantpay.core.presentation.dtos;

import com.instantpay.core.domain.model.UserType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request DTO para criação de usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record CreateUserRequest(
        @NotBlank(message = "Documento (CPF/CNPJ) é obrigatório")
        @Pattern(regexp = "^\\d{11}$|^\\d{14}$", message = "Documento deve ser CPF (11 dígitos) ou CNPJ (14 dígitos) apenas números")
        String document,

        @NotBlank(message = "E-mail é obrigatório")
        @Email(message = "E-mail inválido")
        @Size(max = 255, message = "E-mail deve ter no máximo 255 caracteres")
        String email,

        @NotBlank(message = "Nome completo é obrigatório")
        @Size(min = 2, max = 255, message = "Nome deve ter entre 2 e 255 caracteres")
        String fullName,

        @NotBlank(message = "Senha é obrigatória")
        @Size(min = 8, max = 100, message = "Senha deve ter entre 8 e 100 caracteres")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,}$",
                message = "Senha deve conter: maiúscula, minúscula, número e caractere especial")
        String password
) {
    public UserType userType() {
        return document.length() == 11 ? UserType.COMMON : UserType.MERCHANT;
    }
}