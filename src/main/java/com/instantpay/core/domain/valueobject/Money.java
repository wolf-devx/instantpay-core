package com.instantpay.core.domain.valueobject;

import com.instantpay.core.domain.exception.InvalidAmountException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Regras monetárias compartilhadas pelo domínio.
 *
 * <p>O sistema opera exclusivamente com duas casas decimais (centavos). Este
 * utilitário centraliza a normalização para que nenhuma camada possa gravar
 * um valor com precisão diferente da aplicada pelo banco
 * ({@code NUMERIC(19,2)}).
 *
 * <p>Sem essa normalização, a API pode responder um saldo (por exemplo
 * {@code 100.005}) diferente do efetivamente gravado ({@code 100.01}), o que
 * quebra a reconciliação entre o que o cliente vê e o que o ledger registra.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public final class Money {

    /**
     * Casas decimais suportadas (centavos).
     */
    public static final int SCALE = 2;

    private Money() {
        throw new IllegalStateException("Classe utilitária não pode ser instanciada");
    }

    /**
     * Normaliza um valor monetário para exatamente duas casas decimais.
     *
     * <p>Utiliza {@link RoundingMode#UNNECESSARY}: qualquer fração além de
     * centavos é considerada erro de entrada do cliente e rejeitada, em vez de
     * ser silenciosamente arredondada.
     *
     * @param amount    valor a normalizar
     * @param operation nome da operação, usado na mensagem de erro
     * @return valor com escala 2
     * @throws InvalidAmountException se o valor for nulo ou tiver mais de 2 casas
     */
    public static BigDecimal normalize(BigDecimal amount, String operation) {
        if (amount == null) {
            throw new InvalidAmountException("Valor da " + operation + " é obrigatório");
        }
        try {
            return amount.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new InvalidAmountException(
                    String.format("Valor inválido para %s: %s. Máximo de %d casas decimais.",
                            operation, amount.toPlainString(), SCALE));
        }
    }

    /**
     * Verifica se o valor respeita a escala monetária do sistema.
     *
     * @param amount valor a verificar
     * @return {@code true} se o valor tem no máximo {@link #SCALE} casas decimais
     */
    public static boolean hasValidScale(BigDecimal amount) {
        return amount != null && amount.scale() <= SCALE;
    }

    /**
     * Zera um valor monetário, normalizando a escala.
     */
    public static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE, RoundingMode.UNNECESSARY);
    }
}
