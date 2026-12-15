package com.instantpay.core;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Classe principal da aplicação InstantPay Core.
 *
 * <p>Motor de Processamento de Pagamentos e Carteira Digital (estilo Pix).
 * Arquitetura baseada em Clean Architecture / Package-by-Feature com separação clara de:
 * <ul>
 *   <li>domain - Entidades, regras de negócio puras, repositórios (interfaces)</li>
 *   <li>application - Casos de uso, services, ports (in/out), DTOs</li>
 *   <li>infrastructure - JPA, Messaging, HTTP Clients, Cache, Security</li>
 *   <li>presentation - Controllers, DTOs de API, Advice, Docs</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
@EnableTransactionManagement
public class InstantPayCoreApplication {

    private static final Logger log = LoggerFactory.getLogger(InstantPayCoreApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(InstantPayCoreApplication.class, args);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("╔══════════════════════════════════════════════════════════════╗");
        log.info("║                    INSTANTPAY CORE STARTED                    ║");
        log.info("║              Motor de Pagamentos e Carteira Digital           ║");
        log.info("╠══════════════════════════════════════════════════════════════╣");
        log.info("║  Swagger UI:      http://localhost:8080/api/swagger-ui.html   ║");
        log.info("║  API Docs:        http://localhost:8080/api/v3/api-docs       ║");
        log.info("║  Actuator Health: http://localhost:8080/api/actuator/health   ║");
        log.info("║  MailHog UI:      http://localhost:8025                       ║");
        log.info("║  RabbitMQ UI:     http://localhost:15672 (instantpay/instantpay)║");
        log.info("║  WireMock Admin:  http://localhost:8089/__admin               ║");
        log.info("╚══════════════════════════════════════════════════════════════╝");
    }

    /**
     * Executor para operações assíncronas com Virtual Threads (Java 21+).
     */
    @Bean(name = "virtualThreadExecutor")
    public ExecutorService virtualThreadExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /**
     * Registry de Circuit Breakers para monitoramento via Actuator.
     */
    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry() {
        return CircuitBreakerRegistry.ofDefaults();
    }

    /**
     * Registry de Retries para monitoramento via Actuator.
     */
    @Bean
    public RetryRegistry retryRegistry() {
        return RetryRegistry.ofDefaults();
    }
}