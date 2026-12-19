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
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * Cliente HTTP para serviço de Antifraude (WireMock no Docker).
 *
 * <p>Configurado com:
 * - Timeout configurável
 * - Circuit Breaker (Resilience4j)
 * - Retry com Exponential Backoff
 * - RestClient (Spring 6.1+)
 *
 * <p>Importante: as exceções de domínio ({@link AntifraudTimeoutException} e
 * {@link AntifraudUnavailableException}) são lançadas diretamente para que os
 * aspects do Resilience4j consigam registrá-las e aplicar retry/circuit breaker
 * conforme a configuração de {@code application.yml}.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public class AntifraudClient implements AntifraudClientPort {

    private static final Logger log = LoggerFactory.getLogger(AntifraudClient.class);

    /**
     * Limite da mensagem de erro registrada em log.
     */
    private static final int MAX_LOG_LENGTH = 500;

    private final RestClient restClient;
    private final long timeoutMs;

    public AntifraudClient(RestClient restClient, long timeoutMs) {
        this.restClient = restClient;
        this.timeoutMs = timeoutMs;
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
        } catch (AntifraudTimeoutException | AntifraudUnavailableException e) {
            // Exceções de domínio já traduzidas: deixar o Resilience4j contabilizar
            throw e;
        } catch (RestClientException e) {
            // O timeout pode chegar como ResourceAccessException (falha de conexão)
            // ou como RestClientException genérica envolvendo SocketTimeoutException
            // (leitura da resposta), dependendo do request factory utilizado.
            if (isTimeout(e)) {
                log.error("Antifraud request timed out after {} ms", timeoutMs);
                throw new AntifraudTimeoutException(timeoutMs);
            }
            // O detalhe técnico (incluindo o corpo HTTP devolvido pelo provedor)
            // fica apenas no log. A exceção carrega a causa para diagnóstico,
            // mas a mensagem pública é curta e estável — assim, nem a resposta
            // HTTP ao cliente nem a coluna failure_reason carregam payload bruto.
            log.error("Antifraud client error: {}", truncate(e.getMessage()));
            throw new AntifraudUnavailableException(e);
        }
    }

    /**
     * Limita o tamanho da mensagem registrada em log, evitando poluição por
     * corpos de resposta extensos do provedor externo.
     */
    private String truncate(String message) {
        if (message == null) {
            return "(sem mensagem)";
        }
        return message.length() > MAX_LOG_LENGTH ? message.substring(0, MAX_LOG_LENGTH) + "..." : message;
    }

    /**
     * Fallback para Circuit Breaker aberto ou exceções registradas.
     *
     * <p>Preserva o tipo original da falha (timeout continua sendo timeout;
     * indisponibilidade continua sendo indisponibilidade).
     */
    private AntifraudResponse fallbackAuthorize(AntifraudRequest request, Throwable throwable) {
        log.warn("Circuit breaker open/fallback for antifraud on transfer: {} - cause: {}",
                request.transferId(), throwable.toString());

        if (throwable instanceof AntifraudTimeoutException timeoutException) {
            throw timeoutException;
        }
        if (throwable instanceof AntifraudUnavailableException unavailableException) {
            throw unavailableException;
        }
        throw new AntifraudUnavailableException("Antifraud service unavailable (circuit breaker open)");
    }

    private boolean isTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SocketTimeoutException || current instanceof TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
