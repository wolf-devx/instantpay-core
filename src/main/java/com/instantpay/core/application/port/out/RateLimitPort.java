package com.instantpay.core.application.port.out;

/**
 * Porta de saída para limitação de requisições.
 *
 * <p>Permite proteger operações sensíveis (autenticação, cadastro,
 * transferência) contra força bruta, enumeração de contas e abuso de volume.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface RateLimitPort {

    /**
     * Verifica se a operação está dentro do limite da regra.
     *
     * @param rule     nome da regra (ex.: {@code login-document})
     * @param identity identidade do solicitante (ex.: documento, usuário, IP)
     * @return {@code true} se a requisição foi contabilizada e está permitida
     */
    boolean tryAcquire(String rule, String identity);

    /**
     * Contabiliza a operação e falha se o limite da regra for excedido.
     *
     * @param rule     nome da regra
     * @param identity identidade do solicitante
     * @throws com.instantpay.core.domain.exception.RateLimitExceededException se o limite for excedido
     */
    void enforce(String rule, String identity);

    /**
     * Segundos restantes na janela atual da regra (0 se não houver janela ativa).
     */
    long retryAfterSeconds(String rule, String identity);
}
