package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando usuário já existe (documento ou e-mail duplicado).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class UserAlreadyExistsException extends DomainException {

    public UserAlreadyExistsException(String documentOrEmail) {
        super("USER_ALREADY_EXISTS",
                String.format("Usuário já cadastrado com documento ou e-mail: %s", documentOrEmail));
    }

    public UserAlreadyExistsException(String field, String value) {
        super("USER_ALREADY_EXISTS",
                String.format("Usuário já cadastrado com %s: %s", field, value));
    }
}