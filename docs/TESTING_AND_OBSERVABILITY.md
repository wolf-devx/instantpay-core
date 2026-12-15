# Testes e Observabilidade - InstantPay Core

> Guia completo de estratégia de testes, execução, concorrência e observabilidade.

---

## 🧪 Estratégia de Testes

### Pirâmide de Testes

```mermaid
graph TB
    subgraph "Testes Unitários (Rápidos, Isolados, Mockito)"
        UT1[CreateUserServiceTest]
        UT2[DepositServiceTest]
        UT3[TransferServiceTest<br/>12 cenários]
    end
    
    subgraph "Testes de Integração (Containers Reais, Testcontainers)"
        IT1[FullFlowIntegrationTest<br/>8 cenários E2E]
        IT2[ConcurrencyTest<br/>10 Virtual Threads]
    end
    
    subgraph "Testes de Contrato / API (Opcional)"
        CT[WireMock Contract Tests]
    end
    
    UT1 --> IT1
    UT2 --> IT1
    UT3 --> IT1
    IT1 --> IT2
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

# Com relatório de cobertura
./mvnw test jacoco:report
# Abrir: target/site/jacoco/index.html
```

**O que testa (TransferServiceTest - 12 cenários):**

| Teste | Cenário |
|---|---|
| `shouldProcessCompleteTransferSuccessfully` | Fluxo feliz: aprovação antifraude + débito/crédito |
| `shouldReturnCachedResponseWhenIdempotencyKeyExists` | Idempotência Redis |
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
# Testes de integração (sobem PostgreSQL, Redis, RabbitMQ, WireMock reais)
./mvnw verify -Dtest=FullFlowIntegrationTest

# Ou todos os testes de integração
./mvnw verify -Dtest=*IntegrationTest

# Pular testes unitários (mais rápido)
./mvnw verify -DskipUnitTests -Dtest=*IntegrationTest
```

**Containers Reais Subidos:**
- PostgreSQL 16 (com schema Flyway)
- Redis 7
- RabbitMQ 3.13 Management
- WireMock 3.5.4 (com mappings de antifraude)

**Cenários E2E (FullFlowIntegrationTest):**

| Teste | Descrição |
|---|---|
| `shouldCompleteFullFlowWithApprovedTransfer` | Cadastro → Login → Depósito → Transferência ≤ R$ 10k (APROVADA) |
| `shouldRejectTransferAboveTenThousand` | Transferência > R$ 10k (NEGADA pelo WireMock) |
| `shouldReturnCachedResponseOnDuplicateIdempotencyKey` | Idempotência real Redis |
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
./mvnw test -Dtest=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking

# Ver logs de concorrência
./mvnw test -Dtest=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking 2>&1 | grep -E "(Successful|Failed|Final balance)"
```

**Resultado Esperado:**
```
Successful transfers: 10
Failed transfers: 0
Final balance: 5000.00  # 15000 - (10 * 1000)
```

---

## 📊 Observabilidade

### Logs Estruturados (JSON + MDC)

**Configuração:** `logback-spring.xml` + `CorrelationIdFilter`

**Formato JSON (Logstash):**
```json
{
  "@timestamp": "2024-01-15T10:30:45.123Z",
  "level": "INFO",
  "thread": "http-nio-8080-exec-1",
  "logger": "c.i.c.p.c.TransferController",
  "message": "Transfer completed - transferId: abc-123, status: COMPLETED",
  "correlationId": "req-456-uuid",
  "application": "instantpay-core",
  "environment": "docker"
}
```

**Correlation ID Flow:**
```mermaid
sequenceDiagram
    Client->>API: X-Correlation-ID: abc-123 (ou auto-gerado)
    API->>MDC: MDC.put("correlationId", "abc-123")
    API->>Logs: Todos logs incluem correlationId
    API->>Redis: Operações com correlationId
    API->>RabbitMQ: Headers incluem correlationId
    API->>WireMock: Header X-Correlation-ID propagado
    API-->>Client: X-Correlation-ID: abc-123 (response header)
```

### Como Inspecionar Logs

```bash
# Docker - logs estruturados JSON
docker-compose logs -f app | jq .

# Filtrar por correlationId
docker-compose logs app | jq 'select(.correlationId == "abc-123")'

# Filtrar por nível
docker-compose logs app | jq 'select(.level == "ERROR")'

# Buscar transferência específica
docker-compose logs app | jq 'select(.message | contains("transferId"))'
```

### Métricas (Actuator + Prometheus)

**Endpoints:**
| Endpoint | Descrição |
|---|---|
| `/actuator/health` | Health checks (DB, Redis, RabbitMQ, Disk) |
| `/actuator/health/liveness` | Liveness probe (K8s) |
| `/actuator/health/readiness` | Readiness probe (K8s) |
| `/actuator/metrics` | Lista todas métricas |
| `/actuator/metrics/{name}` | Detalhe de uma métrica |
| `/actuator/prometheus` | Formato Prometheus (scrape) |

**Métricas-Chave:**

| Métrica | Tipo | Descrição |
|---|---|---|
| `http.server.requests` | Timer | Latência, contagem por URI/method/status |
| `resilience4j.circuitbreaker.calls` | Counter | Chamadas CB (success/failure/ignored) |
| `resilience4j.circuitbreaker.state` | Gauge | Estado CB (CLOSED/OPEN/HALF_OPEN) |
| `resilience4j.retry.calls` | Counter | Tentativas de retry |
| `jvm.memory.used` | Gauge | Memória heap usada |
| `jvm.threads.live` | Gauge | Threads ativas (inclui virtual) |
| `db.pool.active` | Gauge | Conexões HikariCP ativas |
| `db.pool.idle` | Gauge | Conexões HikariCP ociosas |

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
    {"title": "DB Pool Usage", "targets": [{"expr": "db_pool_active / db_pool_max"}]},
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
| `transfer.completed` | Eventos de transferência (success + failed) | 1 por transferência |
| `notification.email.send` | E-mails a enviar | 2 por transferência (payer + payee) |
| `notification.email.send.retry` | Retry com TTL 30s | Apenas durante falhas |
| `transfer.completed.dlq` | Dead letter transfer events | 0 (se tudo OK) |
| `notification.email.send.dlq` | Dead letter emails | 0 (se tudo OK) |

### Testar Falha de E-mail (DLQ)

```bash
# 1. Parar MailHog
docker-compose stop mailhog

# 2. Fazer transferência (gera evento no RabbitMQ)
# 3. Aguardar retries (5 tentativas: 2s, 4s, 8s, 16s, 32s = ~62s)
# 4. Verificar DLQ
curl -u instantpay:instantpay http://localhost:15672/api/queues/%2F/notification.email.send.dlq | jq .messages

# 5. Reiniciar MailHog e reprocessar (manual via UI ou script)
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
./mvnw test -Dtest=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking
```

### E-mail Não Chega no MailHog

```bash
# 1. Verificar fila notification.email.send
curl -u instantpay:instantpay http://localhost:15672/api/queues/%2F/notification.email.send

# 2. Verificar consumer rodando
docker-compose logs app | grep -i "notification\|email\|rabbit"

# 3. Verificar DLQ
curl -u instantpay:instantpay http://localhost:15672/api/queues/%2F/notification.email.send.dlq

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

- [ ] Logs JSON com `correlationId` aparecem no `docker-compose logs -f app | jq .`
- [ ] `X-Correlation-ID` propagado no response header
- [ ] `/actuator/health` retorna `UP` com checks: db, redis, rabbit, disk
- [ ] `/actuator/prometheus` expõe métricas `http_server_requests`, `resilience4j.*`, `jvm.*`
- [ ] RabbitMQ Management UI mostra filas com mensagens processadas
- [ ] WireMock Admin UI mostra requests de antifraude recebidos
- [ ] MailHog UI mostra e-mails de transferência (sucesso + falha)
- [ ] Teste de concorrência passa: 10 threads, saldo final correto, nunca negativo