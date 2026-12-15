package com.instantpay.core.infrastructure.config;

import com.instantpay.core.infrastructure.http.client.AntifraudClient;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Configuração do RestClient para AntifraudClient.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Configuration
@RequiredArgsConstructor
public class RestClientConfig {

    @Value("${app.antifraud.base-url:http://localhost:8089}")
    private String antifraudBaseUrl;

    @Value("${app.antifraud.timeout-ms:2000}")
    private int timeoutMs;

    @Bean
    public RestClient antifraudRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);

        return RestClient.builder()
                .baseUrl(antifraudBaseUrl)
                .requestFactory(factory)
                .defaultHeader("Content-Type", "application/json")
                .defaultHeader("Accept", "application/json")
                .build();
    }

    @Bean
    public AntifraudClient antifraudClient(RestClient antifraudRestClient) {
        return new AntifraudClient(antifraudRestClient);
    }

    // ==========================================
    // Resilience4j Configurations (programáticas para Actuator)
    // ==========================================

    @Bean
    public CircuitBreakerConfig antifraudCircuitBreakerConfig() {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .permittedNumberOfCallsInHalfOpenState(3)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .failureRateThreshold(50)
                .slowCallRateThreshold(100)
                .slowCallDurationThreshold(Duration.ofSeconds(5))
                .recordExceptions(
                        java.io.IOException.class,
                        java.util.concurrent.TimeoutException.class,
                        org.springframework.web.client.ResourceAccessException.class
                )
                .build();
    }

    @Bean
    public RetryConfig antifraudRetryConfig() {
        return RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(500))
                .enableExponentialBackoff(2, Duration.ofSeconds(5))
                .retryExceptions(
                        java.io.IOException.class,
                        java.util.concurrent.TimeoutException.class,
                        org.springframework.web.client.ResourceAccessException.class
                )
                .build();
    }

    @Bean
    public TimeLimiterConfig antifraudTimeLimiterConfig() {
        return TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofMillis(timeoutMs))
                .build();
    }
}