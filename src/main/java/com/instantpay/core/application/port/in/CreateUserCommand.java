package com.instantpay.core.application.port.in;

import com.instantpay.core.domain.model.UserType;

/**
 * Interface para comandos de criação de usuário.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface CreateUserCommand {

    UserType getUserType();

    String getDocument();

    String getEmail();

    String getFullName();

    String getPassword();
}