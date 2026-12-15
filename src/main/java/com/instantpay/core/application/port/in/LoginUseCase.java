package com.instantpay.core.application.port.in;

import com.instantpay.core.application.dto.LoginCommand;
import com.instantpay.core.application.dto.TokenResponse;

/**
 * Porta de Entrada (Use Case) para Login/Autenticação.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface LoginUseCase {

    /**
     * Executa o login do usuário.
     *
     * @param command credenciais de login
     * @return tokens de acesso e refresh
     * @throws InvalidCredentialsException se credenciais forem inválidas
     * @throws UserInactiveException se usuário estiver inativo
     */
    TokenResponse execute(LoginCommand command);
}