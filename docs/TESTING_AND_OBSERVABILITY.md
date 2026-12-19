# Testes e Observabilidade - InstantPay Core

> Guia completo de estratégia de testes, execução, concorrência e observabilidade.

---

## 🧪 Estratégia de Testes

### Pirâmide de Testes

```mermaid
graph TB
    subgraph "Testes Unitários (Rápidos, Isolados, Mockito) — 91 testes"
        UT1[CreateUserServiceTest]
        UT2[DepositServiceTest]
        UT3[GetWalletServiceTest]
        UT4[TransferServiceTest<br/>22 cenários]
        UT5[IdempotencyServiceTest]
        UT6[NotificationDeduplicationServiceTest]
        UT7[AntifraudClientTest / EmailClientTest]
        UT8[OutboxPublisherTest / OutboxServiceTest]
        UT9[NotificationConsumerTest]
    end
    
    subgraph "Testes de Integração (Containers Reais, Testcontainers) — 11 testes"
        IT1[FullFlowIntegrationTest<br/>11 cenários E2E<br/>inclui concorrência com 10 Virtual Threads]
    end
    
    UT1 --> IT1
    UT2 --> IT1
    UT3 --> IT1
    UT4 --> IT1
    UT5 --> IT1
    UT6 --> IT1
    UT7 --> IT1
    UT8 --> IT1
    UT9 --> IT1
```

### Cobertura Alvo

| Camada | Meta | Ferramenta |
|---|---|---|
| Domain Services | 100% | JUnit 5 + Mockito |
| Application Services | 100% | JUnit 5 + Mockito |
| Controllers (Web Layer) | 90% | MockMvc + Testcontainers |
| Infra (Repositories, Clients) | 80% | Testcontainers |

---

## 🏃 Executando os Testes

### Testes Unitários (Mockito)

```bash
# Todos os testes unitários
./mvnw test

# Apenas uma classe
./mvnw test -Dtest=TransferServiceTest
```

> Os testes unitários **não exigem broker**: no profile `unit-test` os listeners do RabbitMQ
> ficam desligados (`spring.rabbitmq.listener.simple.auto-startup=false`), de modo que a
> suíte passa mesmo com um RabbitMQ local em execução com credenciais diferentes.
> O projeto **não** configura o plugin JaCoCo no `pom.xml`; para gerar cobertura é preciso
> adicionar o plugin (ou usar um agente externo).

**O que testa (TransferServiceTest - 22 cenários):**

| Teste | Cenário |
|---|---|
| `shouldProcessCompleteTransferSuccessfully` | Fluxo feliz: aprovação antifraude + débito/crédito |
| `shouldReturnCachedResponseWhenIdempotencyKeyExists` | Idempotência Redis (sucesso cacheado) |
| `shouldReplayCachedFailure` | Falha do antifraude cacheada é replayada |
| `shouldReturnConflictWhenIdempotencyKeyIsProcessing` | Chave em `PROCESSING` → 409 |
| `shouldRecoverCompletedTransferFromDatabase` | Fallback ao banco (cache expirado) |
| `shouldRecoverFailedTransferFromDatabase` | Fallback ao banco para falha persistida |
| `shouldRejectWhenPayerIsMerchant` | Bloqueio MERCHANT |
| `shouldRejectSelfTransfer` | Auto-transferência |
| `shouldRejectWhenInsufficientBalance` | Saldo insuficiente |
| `shouldRejectWhenAntifraudDeniesHighAmount` | Antifraude nega > R$ 10k |
| `shouldPropagateTimeoutAndMarkTransferFailed` | Timeout antifraude |
| `shouldPropagateUnavailableWhenServiceDown` | Circuit Breaker OPEN |
| `shouldRejectBelowMinimumAmount` | Valor < mínimo |
| `shouldRejectAboveMaximumAmount` | Valor > máximo |
| `shouldLockWalletsInAscendingIdOrder` | **Deadlock prevention** |
| `shouldRejectWhenPayerInactive` / `PayeeInactive` | Usuários inativos |
| `shouldRejectWhenPayeeNotFound` | Recebedor inexistente |

### Testes de Integração (Testcontainers)

```bash
# Todos os testes de integração (sobem PostgreSQL, Redis, RabbitMQ, WireMock, MailHog reais)
./mvnw verify -DskipITs=false

# Apenas uma classe de integração
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest

# Apenas um método
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking
```

> `-Dtest` é do **Surefire** (unitários); o **Failsafe** usa `-Dit.test`. Os testes de
> integração ficam fora da fase `test` e rodam na fase `verify` (desabilitados por padrão,
> habilitados com `-DskipITs=false`).

**Containers Reais Subidos:**
- PostgreSQL 16 (com schema Flyway)
- Redis 7
- RabbitMQ 3.13 Management
- WireMock 3.5.4 (com mappings de antifraude)
- MailHog (SMTP + Web UI, para verificar destinatário e corpo dos e-mails)

**Cenários E2E (FullFlowIntegrationTest - 11 testes):**

| Teste | Descrição |
|---|---|
| `shouldCompleteFullFlowWithApprovedTransfer` | Cadastro → Login → Depósito → Transferência ≤ R$ 10k (APROVADA) |
| `shouldRejectTransferAboveTenThousand` | Transferência > R$ 10k (NEGADA pelo WireMock) |
| `shouldPersistFailedTransferAndReplayFailure` | Falha persistida e replayada na segunda chamada |
| `shouldReturnCachedResponseOnDuplicateIdempotencyKey` | Idempotência real Redis |
| `shouldSendEmailsToRealRecipients` | E-mails enviados aos destinatários reais (pagador e recebedor) |
| `shouldNotifyOnlyPayerWhenTransferFails` | Em falha, só o pagador é notificado |
| `shouldPersistEventInOutboxAndPublishAfterCommit` | Evento gravado na outbox e publicado após o commit |
| `shouldBlockMerchantFromSendingTransfer` | MERCHANT bloqueado |
| `shouldBlockSelfTransfer` | Auto-transferência bloqueada |
| `shouldRejectInsufficientBalance` | Saldo insuficiente |
| `shouldHandleConcurrentTransfersWithPessimisticLocking` | **10 Virtual Threads concorrentes** |

---

## ⚡ Teste de Concorrência (Virtual Threads)

### O Problema

Transferências simultâneas da mesma conta podem causar **race condition** e saldo negativo se não houver locking correto.

### A Solução Testada

```java
@Test
@DisplayName("Concorrência: 10 transferências simultâneas - Pessimistic Locking previne saldo negativo")
void shouldHandleConcurrentTransfersWithPessimisticLocking() throws Exception {
    // Setup: Saldo R$ 15.000
    // 10 threads concorrentes → transferências de R$ 1.000 cada
    // Virtual Threads (Java 21) para simular carga real
    
    ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    int numberOfTransfers = 10;
    BigDecimal transferAmount = new BigDecimal("1000.00");
    
    CompletableFuture<MvcResult>[] futures = IntStream.range(0, numberOfTransfers)
        .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
            // POST /api/v1/transfers com Idempotency-Key única
        }, executor))
        .toArray(CompletableFuture[]::new);
    
    // Aguardar todas
    // Verificar: saldo final = 15000 - (sucessos * 1000)
    // NUNCA negativo!
}
```

### Por que Virtual Threads?

| Thread Tradicional | Virtual Thread (Java 21) |
|---|---|
| ~1MB stack cada | ~1KB stack inicial |
| Limitado pelo OS (~10k) | Milhões possíveis |
| Pool fixo caro | Criadas sob demanda |
| Bloqueiam kernel | Parking no user-space |

### Executar Teste de Concorrência

```bash
# Requer Docker rodando (Testcontainers)
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking

# Ver logs de concorrência
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking 2>&1 | grep -E "(Successful|Failed|Final balance)"
```

**Resultado Esperado:**
```
Successful transfers: 10
Failed transfers: 0
Final balance: 5000.00  # 15000 - (10 * 1000)
```

---

## 📊 Observabilidade

### Logs (texto + MDC)

**Configuração:** `logback-spring.xml` + `CorrelationIdFilter`

O Logback atual emite **logs em texto** (appenders de console e arquivo), sem encoder JSON.
O `CorrelationIdFilter` coloca o `correlationId` no **MDC** durante o processamento da requisição
e o devolve no header de resposta `X-Correlation-ID`.

**Correlation ID Flow:**
```mermaid
sequenceDiagram
    Client->>API: X-Correlation-ID: abc-123 (ou auto-gerado)
    API->>MDC: MDC.put("correlationId", "abc-123")
    API->>Logs: contexto de log com correlationId (via MDC)
    API->>Redis: chave de idempotência é independente do correlationId
    API->>RabbitMQ: correlationId vai no payload do evento de domínio
    API-->>Client: X-Correlation-ID: abc-123 (response header)
```

### Como Inspecionar Logs

```bash
# Docker - logs da aplicação
docker-compose logs -f app

# Filtrar por correlationId
docker-compose logs app | grep "abc-123"

# Filtrar por nível
docker-compose logs app | grep "ERROR"

# Buscar transferência específica
docker-compose logs app | grep "transferId"
```

### Métricas (Actuator + Prometheus)

**Endpoints:**
| Endpoint | Descrição |
|---|---|
| `/api/actuator/health` | Health checks (DB, Redis, RabbitMQ, Disk) |
| `/api/actuator/health/liveness` | Liveness probe (K8s) |
| `/api/actuator/health/readiness` | Readiness probe (K8s) |
| `/api/actuator/metrics` | Lista todas métricas |
| `/api/actuator/metrics/{name}` | Detalhe de uma métrica |
| `/api/actuator/prometheus` | Formato Prometheus (scrape) |

**Métricas-Chave:**

| Métrica | Tipo | Descrição |
|---|---|---|
| `http.server.requests` | Timer | Latência, contagem por URI/method/status |
| `resilience4j.circuitbreaker.calls` | Counter | Chamadas CB (success/failure/ignored) |
| `resilience4j.circuitbreaker.state` | Gauge | Estado CB (CLOSED/OPEN/HALF_OPEN) |
| `resilience4j.retry.calls` | Counter | Tentativas de retry |
| `jvm.memory.used` | Gauge | Memória heap usada |
| `jvm.threads.live` | Gauge | Threads ativas (inclui virtual) |
| `hikaricp.connections.active` | Gauge | Conexões HikariCP ativas |
| `hikaricp.connections.idle` | Gauge | Conexões HikariCP ociosas |
| `hikaricp.connections.max` | Gauge | Limite de conexões do pool |
| `instantpay.notifications.dlq.messages` | Counter | Mensagens que esgotaram o retry e foram para a DLQ |

**Exemplo Prometheus Query:**
```promql
# Taxa de erro HTTP 5xx
rate(http_server_requests_seconds_count{status=~"5.."}[5m])

# Latência p99 transferências
histogram_quantile(0.99, rate(http_server_requests_seconds_bucket{uri="/api/v1/transfers"}[5m]))

# Estado Circuit Breaker antifraude
resilience4j_circuitbreaker_state{name="antifraud"}

# Tentativas de retry antifraude
rate(resilience4j_retry_calls_total{name="antifraud",result="retry"}[5m])
```

### Grafana Dashboard Sugerido

```json
{
  "panels": [
    {"title": "HTTP Request Rate", "targets": [{"expr": "rate(http_server_requests_seconds_count[1m])"}]},
    {"title": "HTTP Latency p99", "targets": [{"expr": "histogram_quantile(0.99, rate(http_server_requests_seconds_bucket[5m]))"}]},
    {"title": "Error Rate", "targets": [{"expr": "rate(http_server_requests_seconds_count{status=~\"5..\"}[5m])"}]},
    {"title": "Circuit Breaker State", "targets": [{"expr": "resilience4j_circuitbreaker_state"}]},
    {"title": "Retry Attempts", "targets": [{"expr": "rate(resilience4j_retry_calls_total[5m])"}]},
    {"title": "JVM Memory", "targets": [{"expr": "jvm_memory_used_bytes / jvm_memory_max_bytes"}]},
    {"title": "DB Pool Usage", "targets": [{"expr": "hikaricp_connections_active / hikaricp_connections_max"}]},
    {"title": "DLQ Messages", "targets": [{"expr": "increase(instantpay_notifications_dlq_messages_total[1h])"}]},
    {"title": "Virtual Threads", "targets": [{"expr": "jvm_threads_live"}]}
  ]
}
```

---

## 🐰 Inspecionando RabbitMQ

### Management UI
**URL:** http://localhost:15672  
**Credenciais:** `instantpay` / `instantpay`

### Verificar Filas

```bash
# Via CLI (docker)
docker-compose exec rabbitmq rabbitmqctl list_queues name messages messages_ready messages_unacked

# Via HTTP API
curl -u instantpay:instantpay http://localhost:15672/api/queues | jq '.[] | {name: .name, messages: .messages, ready: .messages_ready, unacked: .messages_unacked}'
```

### Estrutura Esperada

| Fila | Propósito | Mensagens Esperadas |
|---|---|---|
| `transfer.completed` | Eventos de transferência (`transfer.completed` + `transfer.failed`) | 1 por transferência |
| `notification.email.send` | Evento `UserCreatedEvent` (e-mail de boas-vindas) | 1 por usuário criado |
| `transfer.completed.dlq` | Dead letter transfer events | 0 (se tudo OK) |
| `notification.email.send.dlq` | Dead letter emails | 0 (se tudo OK) |

> Não há fila de retry: o retry acontece no listener container (5 tentativas). O
> `DeadLetterConsumer` consome as DLQs e registra log estruturado + incrementa a métrica
> `instantpay.notifications.dlq.messages` — por isso a contagem da fila pode voltar a zero.
> Não existe reprocessamento automático documentado.

### Testar Falha de E-mail (DLQ)

```bash
# 1. Parar MailHog
docker-compose stop mailhog

# 2. Fazer transferência (gera evento no RabbitMQ)
# 3. Aguardar retries (5 tentativas: 2s, 4s, 8s, 16s, 32s = ~62s)
# 4. Verificar o log de dead-letter e a métrica
docker-compose logs app | grep "Dead-lettered message received"
curl -u instantpay:instantpay http://localhost:8080/api/actuator/metrics/instantpay.notifications.dlq.messages | jq .

# 5. Reiniciar MailHog
docker-compose start mailhog
```

---

## 🔴 WireMock - Inspecionando Antifraude

### Admin UI
**URL:** http://localhost:8089/__admin

### Verificar Requests Recebidos

```bash
# Todos os requests
curl http://localhost:8089/__admin/requests | jq '.requests[] | {method: .request.method, url: .request.url, body: .request.body}'

# Filtrar por cenário
curl http://localhost:8089/__admin/requests | jq '.requests[] | select(.request.body | contains("15000"))'
```

### Mappings Ativos

```bash
curl http://localhost:8089/__admin/mappings | jq '.mappings[] | {name: .name, priority: .priority, url: .request.urlPathPattern}'
```

**Mappings Configurados:**
| Arquivo | Prioridade | Cenário |
|---|---|---|
| `antifraud-authorize-approved.json` | 10 | Valor ≤ R$ 10.000 → `authorized: true` |
| `antifraud-authorize-denied.json` | 5 | Valor > R$ 10.000 → `authorized: false` |
| `antifraud-authorize-error.json` | 1 | Documento "ERROR_TEST" → HTTP 503 |
| `antifraud-authorize-timeout.json` | 1 | Documento "TIMEOUT_TEST" → Delay 5s |

---

## 🐛 Debugging Comum

### Transferência Travada / Timeout

```bash
# 1. Verificar logs da app
docker-compose logs -f app | grep -i transfer

# 2. Verificar se WireMock respondeu
docker-compose logs wiremock

# 3. Verificar Circuit Breaker state
curl http://localhost:8080/api/actuator/circuitbreakers

# 4. Verificar métricas de retry
curl http://localhost:8080/api/actuator/metrics/resilience4j.retry.calls
```

### Saldo Incorreto / Race Condition

```bash
# 1. Verificar se locks estão ordenados (logs DEBUG)
# application.yml: logging.level.com.instantpay.core: DEBUG

# 2. Verificar versionamento otimista (Wallet.version)
# SELECT * FROM wallets WHERE id = '...';

# 3. Rodar teste de concorrência isolado
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking
```

### E-mail Não Chega no MailHog

```bash
# 1. Verificar fila transfer.completed (e-mails de transferência)
curl -u instantpay:instantpay http://localhost:15672/api/queues/instantpay/transfer.completed

# 2. Verificar consumer rodando
docker-compose logs app | grep -i "notification\|email\|rabbit"

# 3. Verificar DLQ
curl -u instantpay:instantpay http://localhost:15672/api/queues/instantpay/notification.email.send.dlq

# 4. Acessar MailHog UI diretamente
# http://localhost:8025
```

---

## 📈 Benchmark de Performance (Opcional)

### Carga Simples com hey/wrk

```bash
# Instalar hey
go install github.com/rakyll/hey@latest

# 1000 requests, 50 concorrentes - Login
hey -n 1000 -c 50 -m POST \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678901","password":"Senha@123"}' \
  http://localhost:8080/api/v1/auth/login

# Transferências (requer token + idempotency keys únicos)
# Script mais complexo necessário
```

---

## ✅ Checklist de Validação de Observabilidade

- [ ] Logs de texto com `correlationId` (MDC) aparecem no `docker-compose logs -f app`
- [ ] `X-Correlation-ID` propagado no response header
- [ ] `/api/actuator/health` retorna `UP` com checks: db, redis, rabbit, disk
- [ ] `/api/actuator/prometheus` expõe métricas `http_server_requests`, `resilience4j.*`, `jvm.*`, `instantpay_notifications_dlq_messages_total`
- [ ] RabbitMQ Management UI mostra filas com mensagens processadas
- [ ] WireMock Admin UI mostra requests de antifraude recebidos
- [ ] MailHog UI mostra e-mails de transferência (sucesso + falha)
- [ ] Teste de concorrência passa: 10 threads, saldo final correto, nunca negativo