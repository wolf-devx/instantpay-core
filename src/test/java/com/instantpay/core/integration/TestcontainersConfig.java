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

import java.time.Duration;

/**
 * Configuração compartilhada de Testcontainers para testes de integração.
 *
 * <p>Sobe containers reais de:
 * - PostgreSQL 16 (schema criado pelo Flyway via migrations)
 * - Redis 7
 * - RabbitMQ 3.13 Management
 * - WireMock 3.5.4
 * - MailHog (SMTP + API HTTP) - permite validar o destinatário real dos e-mails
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
            .withStartupTimeout(Duration.ofSeconds(120))
            .waitingFor(Wait.forHttp("/__admin/health").forStatusCode(200));

    /**
     * MailHog: captura os e-mails enviados pelo consumer de notificações.
     * A API HTTP (porta 8025) permite validar o destinatário real e o corpo.
     */
    @Container
    static GenericContainer<?> mailhog = new GenericContainer<>(DockerImageName.parse("mailhog/mailhog:v1.0.1"))
            .withExposedPorts(1025, 8025)
            .withStartupTimeout(Duration.ofSeconds(60))
            .waitingFor(Wait.forHttp("/api/v2/messages").forStatusCode(200).forPort(8025));

    /**
     * Injeta as URIs/portas reais dos containers na aplicação Spring.
     *
     * <p>Usa localhost com portas mapeadas, que funcionam no Windows com Docker Desktop.
     * As portas são obtidas dinamicamente via {@code getMappedPort()}.
     */
    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        registry.add("spring.rabbitmq.host", () -> "localhost");
        registry.add("spring.rabbitmq.port", () -> rabbitmq.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
        registry.add("spring.rabbitmq.virtual-host", () -> "/");

        registry.add("spring.mail.host", () -> "localhost");
        registry.add("spring.mail.port", () -> mailhog.getMappedPort(1025));

        registry.add("app.antifraud.base-url",
                () -> "http://localhost:" + wiremock.getMappedPort(8080));
        // Timeout tolerante a ambientes lentos (CI com outros containers em execução).
        // O cenário de timeout é simulado pelo WireMock com delay superior a este valor.
        registry.add("app.antifraud.timeout-ms", () -> "15000");

        registry.add("app.jwt.private-key-path", () -> "keys/private.pem");
        registry.add("app.jwt.public-key-path", () -> "keys/public.pem");
    }
}
