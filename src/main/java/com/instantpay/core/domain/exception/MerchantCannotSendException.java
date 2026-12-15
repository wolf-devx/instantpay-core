package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando lojista (MERCHANT) tenta enviar transferência.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class MerchantCannotSendException extends DomainException {

    public MerchantCannotSendException() {
        super("MERCHANT_CANNOT_SEND", "Lojistas (MERCHANT) não podem enviar transferências, apenas receber");
    }
}