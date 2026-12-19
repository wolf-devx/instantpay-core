package com.instantpay.core.infrastructure.http.client;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;
import com.instantpay.core.domain.exception.AntifraudTimeoutException;
import com.instantpay.core.domain.exception.AntifraudUnavailableException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot3.retry.autoconfigure.RetryAutoConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Testes do {@link AntifraudClient} com os aspects reais do Resilience4j
 * (Retry + Circuit Breaker) via auto-configuração do Spring Boot e um servidor
 * HTTP stub local.
 *
 * <p>Cobre o item 8 (resiliência do antifraude):
 * <ul>
 *   <li>Erro 5xx do serviço vira {@link AntifraudUnavailableException}</li>
 *   <li>Timeout vira {@link AntifraudTimeoutException} (e não "indisponível")</li>
 *   <li>Retry realmente repete a chamada</li>
 *   <li>Fallback do circuit breaker preserva o tipo da exceção original</li>
 * </ul>
 */
@DisplayName("AntifraudClient - Resiliência")
class AntifraudClientTest {

    private static final String AUTHORIZE_PATH = "/api/v1/authorize";
    private static final UUID TRANSACTION_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final int TIMEOUT_MS = 300;

    private StubAntifraudServer server;
    private RestClient restClient;
    private AntifraudRequest request;

    @BeforeEach
    void setUp() throws IOException {
        server = new StubAntifraudServer();
        server.start();

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(TIMEOUT_MS);
        factory.setReadTimeout(TIMEOUT_MS);

        restClient = RestClient.builder()
                .baseUrl(server.baseUrl())
                .requestFactory(factory)
                .build();

        request = new AntifraudRequest(
                UUID.randomUUID(),
                "12345678901",
                "12345678000195",
                new BigDecimal("100.00"),
                "Teste de resiliência"
        );
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    @DisplayName("Deve retornar a resposta aprovada do antifraude")
    void shouldReturnApprovedResponse() {
        // Given
        server.enqueue(StubResponse.ok(approvedBody()));

        // When & Then
        contextRunner(1).run(context -> {
            AntifraudClient client = context.getBean(AntifraudClient.class);

            AntifraudResponse response = client.authorize(request);

            assertThat(response.isApproved()).isTrue();
            assertThat(response.reason()).isEqualTo("APPROVED");
            assertThat(response.riskScore()).isEqualTo(15);
            assertThat(response.transactionId()).isEqualTo(TRANSACTION_ID);
        });

        assertThat(server.requestCount()).isEqualTo(1);
        assertThat(server.lastRequestBody()).contains("12345678901");
    }

    @Test
    @DisplayName("Deve repetir a chamada após erro 5xx e concluir com sucesso")
    void shouldRetryAfterServerErrorAndSucceed() {
        // Given
        server.enqueue(StubResponse.serverError());
        server.enqueue(StubResponse.ok(approvedBody()));

        // When & Then
        contextRunner(3).run(context -> {
            AntifraudClient client = context.getBean(AntifraudClient.class);

            AntifraudResponse response = client.authorize(request);

            assertThat(response.isApproved()).isTrue();
        });

        // A primeira tentativa falhou com 503, a segunda houve sucesso
        assertThat(server.requestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Deve converter erro 5xx em AntifraudUnavailableException após as tentativas")
    void shouldThrowUnavailableWhenServiceKeepsFailing() {
        // Given
        server.enqueue(StubResponse.serverError());
        server.enqueue(StubResponse.serverError());
        server.enqueue(StubResponse.serverError());

        // When & Then
        contextRunner(3).run(context -> {
            AntifraudClient client = context.getBean(AntifraudClient.class);

            assertThatThrownBy(() -> client.authorize(request))
                    .isInstanceOf(AntifraudUnavailableException.class)
                    .hasMessageContaining("503");
        });

        assertThat(server.requestCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("Deve preservar o tipo timeout (não converter em indisponibilidade)")
    void shouldThrowTimeoutPreservingOriginalType() {
        // Given
        server.enqueue(new StubResponse(200, approvedBody(), 1500L));

        // When & Then
        contextRunner(1).run(context -> {
            AntifraudClient client = context.getBean(AntifraudClient.class);

            assertThatThrownBy(() -> client.authorize(request))
                    .isInstanceOf(AntifraudTimeoutException.class)
                    .hasMessageContaining("Timeout");
        });
    }

    @Test
    @DisplayName("Deve acionar o fallback quando o circuit breaker está aberto")
    void shouldUseFallbackWhenCircuitBreakerIsOpen() {
        // When & Then
        contextRunner(1).run(context -> {
            CircuitBreakerRegistry registry = context.getBean(CircuitBreakerRegistry.class);
            registry.circuitBreaker("antifraud").transitionToOpenState();

            AntifraudClient client = context.getBean(AntifraudClient.class);

            assertThatThrownBy(() -> client.authorize(request))
                    .isInstanceOf(AntifraudUnavailableException.class)
                    .hasMessageContaining("circuit breaker");
        });

        // Com o circuit breaker aberto nenhuma requisição HTTP deve ser feita
        assertThat(server.requestCount()).isZero();
    }

    private ApplicationContextRunner contextRunner(int maxAttempts) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        RetryAutoConfiguration.class,
                        CircuitBreakerAutoConfiguration.class))
                .withUserConfiguration(AopConfiguration.class)
                .withBean(RestClient.class, () -> restClient)
                .withBean(AntifraudClient.class, () -> new AntifraudClient(restClient, TIMEOUT_MS))
                .withPropertyValues(
                        "resilience4j.retry.retry-aspect-order=2",
                        "resilience4j.retry.instances.antifraud.max-attempts=" + maxAttempts,
                        "resilience4j.retry.instances.antifraud.wait-duration=10ms",
                        "resilience4j.retry.instances.antifraud.enable-exponential-backoff=false",
                        "resilience4j.retry.instances.antifraud.retry-exceptions[0]="
                                + "com.instantpay.core.domain.exception.AntifraudUnavailableException",
                        "resilience4j.retry.instances.antifraud.retry-exceptions[1]="
                                + "com.instantpay.core.domain.exception.AntifraudTimeoutException",
                        "resilience4j.circuitbreaker.circuit-breaker-aspect-order=1",
                        "resilience4j.circuitbreaker.instances.antifraud.sliding-window-size=10",
                        "resilience4j.circuitbreaker.instances.antifraud.minimum-number-of-calls=10",
                        "resilience4j.circuitbreaker.instances.antifraud.permitted-number-of-calls-in-half-open-state=1",
                        "resilience4j.circuitbreaker.instances.antifraud.wait-duration-in-open-state=60s",
                        "resilience4j.circuitbreaker.instances.antifraud.failure-rate-threshold=50",
                        "resilience4j.circuitbreaker.instances.antifraud.record-exceptions[0]="
                                + "com.instantpay.core.domain.exception.AntifraudUnavailableException",
                        "resilience4j.circuitbreaker.instances.antifraud.record-exceptions[1]="
                                + "com.instantpay.core.domain.exception.AntifraudTimeoutException"
                );
    }

    private String approvedBody() {
        return """
                {
                  "authorized": true,
                  "transactionId": "%s",
                  "reason": "APPROVED",
                  "riskScore": 15,
                  "timestamp": "2026-01-01T12:00:00Z",
                  "details": null
                }
                """.formatted(TRANSACTION_ID);
    }

    /**
     * Habilita o proxy AOP para que os aspects do Resilience4j sejam aplicados
     * ao {@link AntifraudClient}.
     */
    @Configuration
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    static class AopConfiguration {
    }

    /**
     * Resposta programada do serviço de antifraude.
     */
    record StubResponse(int status, String body, long delayMs) {

        static StubResponse ok(String body) {
            return new StubResponse(200, body, 0L);
        }

        static StubResponse serverError() {
            return new StubResponse(503, "{\"error\":\"service unavailable\"}", 0L);
        }
    }

    /**
     * Servidor HTTP mínimo (JDK) que substitui o serviço de antifraude nos testes.
     */
    static final class StubAntifraudServer {

        private final Deque<StubResponse> responses = new ArrayDeque<>();
        private final AtomicInteger requestCount = new AtomicInteger();
        private final AtomicReference<String> lastRequestBody = new AtomicReference<>("");
        private HttpServer httpServer;

        void start() throws IOException {
            httpServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            httpServer.createContext(AUTHORIZE_PATH, this::handle);
            httpServer.start();
        }

        void stop() {
            if (httpServer != null) {
                httpServer.stop(0);
            }
        }

        String baseUrl() {
            return "http://localhost:" + httpServer.getAddress().getPort();
        }

        void enqueue(StubResponse response) {
            responses.add(response);
        }

        int requestCount() {
            return requestCount.get();
        }

        String lastRequestBody() {
            return lastRequestBody.get();
        }

        private void handle(HttpExchange exchange) throws IOException {
            requestCount.incrementAndGet();
            try (InputStream in = exchange.getRequestBody()) {
                lastRequestBody.set(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }

            StubResponse response = responses.poll();
            if (response == null) {
                response = StubResponse.serverError();
            }

            if (response.delayMs() > 0) {
                try {
                    Thread.sleep(response.delayMs());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            byte[] payload = response.body().getBytes(StandardCharsets.UTF_8);
            try {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.status(), payload.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(payload);
                }
            } catch (IOException e) {
                // Cliente pode ter desistido (ex.: timeout) - ignorado de propósito
            }
        }
    }
}
