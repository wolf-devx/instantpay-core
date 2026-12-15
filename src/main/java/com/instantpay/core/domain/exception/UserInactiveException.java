package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando usuário está inativo.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class UserInactiveException extends DomainException {

    public UserInactiveException() {
        super("USER_INACTIVE", "Usuário inativo. Entre em contato com o suporte.");
    }
}