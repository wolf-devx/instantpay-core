package com.instantpay.core.application.port.out;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;

/**
 * Porta de Saída para Cliente de Antifraude.
 *
 * <p>Define o contrato para comunicação com serviço externo de antifraude.
 * Implementado na camada infrastructure (RestClient + WireMock no Docker).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface AntifraudClientPort {

    /**
     * Solicita autorização para uma transferência.
     *
     * @param request dados da transferência para análise
     * @return resposta de autorização
     * @throws AntifraudTimeoutException se timeout configurado for excedido
     * @throws AntifraudUnavailableException se serviço indisponível
     */
    AntifraudResponse authorize(AntifraudRequest request);
}