package com.instantpay.core.infrastructure.http.client;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;
import com.instantpay.core.application.port.out.AntifraudClientPort;
import com.instantpay.core.domain.exception.AntifraudTimeoutException;
import com.instantpay.core.domain.exception.AntifraudUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Cliente HTTP para serviço de Antifraude (WireMock no Docker).
 *
 * <p>Configurado com:
 * - Timeout configurável
 * - Circuit Breaker (Resilience4j)
 * - Retry com Exponential Backoff
 * - RestClient (Spring 6.1+)
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
public class AntifraudClient implements AntifraudClientPort {

    private static final Logger log = LoggerFactory.getLogger(AntifraudClient.class);

    private final RestClient restClient;

    public AntifraudClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    @CircuitBreaker(name = "antifraud", fallbackMethod = "fallbackAuthorize")
    @Retry(name = "antifraud")
    public AntifraudResponse authorize(AntifraudRequest request) {
        log.debug("Calling antifraud service for transfer: {}", request.transferId());

        try {
            return restClient.post()
                    .uri("/api/v1/authorize")
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new AntifraudUnavailableException(
                                String.format("Antifraud service returned %d: %s",
                                        res.getStatusCode().value(), res.getStatusText()));
                    })
                    .body(AntifraudResponse.class);
        } catch (Exception e) {
            log.error("Antifraud client error: {}", e.getMessage());
            throw new AntifraudUnavailableException(e);
        }
    }

    /**
     * Fallback para Circuit Breaker aberto.
     */
    private AntifraudResponse fallbackAuthorize(AntifraudRequest request, Throwable throwable) {
        log.warn("Circuit breaker open for antifraud, rejecting transfer: {}", request.transferId());
        throw new AntifraudUnavailableException("Antifraud service unavailable (circuit breaker open)");
    }
}