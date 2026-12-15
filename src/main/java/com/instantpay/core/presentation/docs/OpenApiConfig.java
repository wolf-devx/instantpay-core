package com.instantpay.core.presentation.docs;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Configuração do SpringDoc OpenAPI (Swagger).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Configuration
public class OpenApiConfig {

    @Value("${server.servlet.context-path:/api}")
    private String contextPath;

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .servers(List.of(
                        new Server().url("http://localhost:8080" + contextPath).description("Local Development"),
                        new Server().url("http://localhost:8080" + contextPath).description("Docker Compose")
                ))
                .info(new Info()
                        .title("InstantPay Core API")
                        .version("1.0.0")
                        .description("""
                                # InstantPay Core - Motor de Pagamentos e Carteira Digital
                                
                                API REST para processamento de pagamentos instantâneos estilo Pix.
                                
                                ## Autenticação
                                Todos os endpoints (exceto cadastro, login e documentação) requerem token JWT:
                                ```
                                Authorization: Bearer <access_token>
                                ```
                                
                                ## Idempotência
                                Endpoints de transferência exigem header `Idempotency-Key` (UUID v4).
                                Se a mesma chave for enviada novamente, a resposta anterior é retornada sem reprocessamento.
                                
                                ## Códigos de Erro (RFC 7807)
                                Erros seguem o padrão Problem Details for HTTP APIs:
                                ```json
                                {
                                  "type": "https://instantpay.core/errors/insufficient-balance",
                                  "title": "Insufficient Balance",
                                  "status": 422,
                                  "detail": "Saldo insuficiente. Saldo atual: 100.00, Valor solicitado: 200.00",
                                  "instance": "/api/v1/transfers",
                                  "trace_id": "uuid-correlation-id"
                                }
                                ```
                                
                                ## Tipos de Usuário
                                - **COMMON** (Pessoa Física - CPF): Pode enviar e receber transferências
                                - **MERCHANT** (Pessoa Jurídica - CNPJ): Apenas recebe transferências
                                
                                ## Fluxo de Transferência
                                1. Validação de idempotência (Redis)
                                2. Verificação de perfil (MERCHANT não pode enviar)
                                3. Validação de saldo do pagador
                                4. Verificação antifraude (WireMock - Circuit Breaker + Retry)
                                5. Débito + Crédito atômico (@Transactional + Pessimistic Lock)
                                6. Publicação de evento no RabbitMQ
                                7. Notificação assíncrona via e-mail (MailHog)
                                """)
                        .contact(new Contact()
                                .name("InstantPay Team")
                                .email("dev@instantpay.example")
                                .url("https://github.com/instantpay/core"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Token JWT obtido via POST /api/v1/auth/login"))
                        .addSecuritySchemes("idempotencyKey", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("Idempotency-Key")
                                .description("Chave de idempotência (UUID) para endpoints de transferência")));
    }
}