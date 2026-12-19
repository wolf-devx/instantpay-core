package com.instantpay.core.infrastructure.config;

import com.instantpay.core.infrastructure.http.client.AntifraudClient;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Configuração do RestClient para AntifraudClient.
 *
 * <p>As configurações de resiliência (Circuit Breaker / Retry) ficam
 * centralizadas em {@code application.yml} e são aplicadas pelo
 * auto-configuration do Resilience4j. Não declarar registries ou configs
 * programáticas aqui para evitar divergência entre YAML e código.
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
    private long timeoutMs;

    @Bean
    public RestClient antifraudRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) timeoutMs);
        factory.setReadTimeout((int) timeoutMs);

        return RestClient.builder()
                .baseUrl(antifraudBaseUrl)
                .requestFactory(factory)
                .defaultHeader("Content-Type", "application/json")
                .defaultHeader("Accept", "application/json")
                .build();
    }

    @Bean
    public AntifraudClient antifraudClient(RestClient antifraudRestClient) {
        return new AntifraudClient(antifraudRestClient, timeoutMs);
    }
}
