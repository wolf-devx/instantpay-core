package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando tentativa de transferência para si mesmo.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class SelfTransferNotAllowedException extends DomainException {

    public SelfTransferNotAllowedException() {
        super("SELF_TRANSFER_NOT_ALLOWED", "Não é permitido transferir para a própria conta");
    }
}