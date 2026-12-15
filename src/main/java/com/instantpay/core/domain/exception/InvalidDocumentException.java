package com.instantpay.core.domain.exception;

/**
 * Exceção lançada quando documento (CPF/CNPJ) é inválido.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class InvalidDocumentException extends DomainException {

    public InvalidDocumentException(String document, String reason) {
        super("INVALID_DOCUMENT",
                String.format("Documento inválido: %s. Motivo: %s", document, reason));
    }

    public InvalidDocumentException(String message) {
        super("INVALID_DOCUMENT", message);
    }
}