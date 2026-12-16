package com.instantpay.core.integration;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Configuração compartilhada de Testcontainers para testes de integração.
 *
 * <p>Sobe containers reais de:
 * - PostgreSQL 16 (schema criado pelo Flyway via migration V1)
 * - Redis 7
 * - RabbitMQ 3.13 Management
 * - WireMock 3.5.4
 *
 * <p>As propriedades dinâmicas são resolvidas por {@link DynamicPropertySource},
 * que só é avaliado <strong>após</strong> o start dos containers pelo
 * TestcontainersExtension. Um bloco estático não pode ser usado aqui, pois
 * {@code getMappedPort()} só é válido depois que o container está em execução.
 */
@Testcontainers
public abstract class TestcontainersConfig {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("instantpay")
            .withUsername("instantpay")
            .withPassword("instantpay");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379)
            .withCommand("redis-server --appendonly yes")
            .waitingFor(Wait.forListeningPort());

    @Container
    static RabbitMQContainer rabbitmq = new RabbitMQContainer(DockerImageName.parse("rabbitmq:3.13-management-alpine"))
            .withExposedPorts(5672, 15672);

    @Container
    static GenericContainer<?> wiremock = new GenericContainer<>(DockerImageName.parse("wiremock/wiremock:3.5.4"))
            .withExposedPorts(8080)
            .withCommand("--port 8080 --root-dir /home/wiremock --global-response-templating --verbose")
            .withClasspathResourceMapping("wiremock", "/home/wiremock", BindMode.READ_ONLY)
            .waitingFor(Wait.forHttp("/__admin/health").forStatusCode(200));

    /**
     * Injeta as URIs/portas reais dos containers na aplicação Spring.
     */
    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        registry.add("spring.rabbitmq.host", rabbitmq::getHost);
        registry.add("spring.rabbitmq.port", () -> rabbitmq.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
        registry.add("spring.rabbitmq.virtual-host", () -> "/");

        registry.add("app.antifraud.base-url",
                () -> "http://" + wiremock.getHost() + ":" + wiremock.getMappedPort(8080));
        // Timeout tolerante a ambientes lentos (CI com outros containers em execução).
        // O cenário de timeout é simulado pelo WireMock com delay superior a este valor.
        registry.add("app.antifraud.timeout-ms", () -> "15000");

        registry.add("app.jwt.private-key-path", () -> "keys/private.pem");
        registry.add("app.jwt.public-key-path", () -> "keys/public.pem");
    }
}
