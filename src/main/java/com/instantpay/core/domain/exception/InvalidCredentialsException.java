package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando credenciais de login são inválidas.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class InvalidCredentialsException extends DomainException {

    public InvalidCredentialsException() {
        super("INVALID_CREDENTIALS", "Documento ou senha inválidos");
    }
}