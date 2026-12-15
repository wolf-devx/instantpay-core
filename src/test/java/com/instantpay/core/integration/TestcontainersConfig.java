package com.instantpay.core.integration;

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
 * Sobe containers reais de:
 * - PostgreSQL 16
 * - Redis 7
 * - RabbitMQ 3.13 Management
 * - WireMock 3.5.4
 */
@Testcontainers
public abstract class TestcontainersConfig {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("instantpay")
            .withUsername("instantpay")
            .withPassword("instantpay")
            .withInitScript("db/migration/V1__create_initial_schema.sql");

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
            .withClasspathResourceMapping("wiremock", "/home/wiremock", org.testcontainers.utility.MountableFile.BindMode.READ_ONLY)
            .waitingFor(Wait.forHttp("/__admin/health").forStatusCode(200));

    static {
        // Configurar propriedades do sistema para os testes
        System.setProperty("spring.datasource.url", postgres.getJdbcUrl());
        System.setProperty("spring.datasource.username", postgres.getUsername());
        System.setProperty("spring.datasource.password", postgres.getPassword());
        System.setProperty("spring.data.redis.host", redis.getHost());
        System.setProperty("spring.data.redis.port", String.valueOf(redis.getMappedPort(6379)));
        System.setProperty("spring.rabbitmq.host", rabbitmq.getHost());
        System.setProperty("spring.rabbitmq.port", String.valueOf(rabbitmq.getMappedPort(5672)));
        System.setProperty("spring.rabbitmq.username", "guest");
        System.setProperty("spring.rabbitmq.password", "guest");
        System.setProperty("spring.rabbitmq.virtual-host", "/");
        System.setProperty("app.antifraud.base-url", "http://" + wiremock.getHost() + ":" + wiremock.getMappedPort(8080));
        System.setProperty("app.antifraud.timeout-ms", "5000");
        System.setProperty("app.jwt.private-key-path", "keys/private.pem");
        System.setProperty("app.jwt.public-key-path", "keys/public.pem");
    }
}