# Arquitetura do InstantPay Core

> Documentação técnica detalhada da arquitetura, decisões de design (ADRs) e diagramas.

---

## 📐 Visão Geral da Arquitetura

O InstantPay Core segue uma **Clean Architecture** adaptada para **Package-by-Feature**, com separação estrita em 4 camadas:

```mermaid
graph TB
    subgraph "Presentation Layer<br/>🎯 Controllers, DTOs, Exception Handling, OpenAPI"
        CTRL[REST Controllers<br/>UserController<br/>WalletController<br/>TransferController]
        DTO[Request/Response DTOs<br/>Bean Validation]
        ADV[GlobalExceptionHandler<br/>RFC 7807 Problem Details]
        DOC[OpenAPI/Swagger Config]
    end

    subgraph "Application Layer<br/>🎯 Use Cases, Ports, DTOs"
        UC1[CreateUserUseCase]
        UC2[LoginUseCase]
        UC3[DepositUseCase]
        UC4[TransferUseCase]
        PORT_IN[Ports In - Interfaces]
        PORT_OUT[Ports Out - Interfaces]
        APP_DTO[Application DTOs]
    end

    subgraph "Domain Layer<br/>🎯 Entities, Events, Exceptions, Repository Interfaces"
        ENT[Entities<br/>User, Wallet, Transfer]
        EVT[Domain Events<br/>TransferCompletedEvent<br/>TransferFailedEvent<br/>UserCreatedEvent]
        EXC[Domain Exceptions<br/>15 tipos tipados]
        REPO[Repository Interfaces<br/>UserRepository<br/>WalletRepository<br/>TransferRepository]
    end

    subgraph "Infrastructure Layer<br/>🎯 Adapters: JPA, Security, Messaging, HTTP, Cache"
        JPA[JPA Entities + Repositories<br/>MapStruct Mappers]
        SEC[JWT RS256<br/>SecurityConfig<br/>JwtAuthenticationFilter]
        MSG[RabbitMQ<br/>OutboxService/OutboxPublisher<br/>EventPublisherImpl<br/>NotificationConsumer]
        HTTP[RestClient + WireMock<br/>AntifraudClient]
        CACHE[Redis<br/>IdempotencyService]
        CONFIG[Spring Configs<br/>Profiles: local/docker/test/unit-test]
    end

    CTRL --> UC1
    CTRL --> UC2
    CTRL --> UC3
    CTRL --> UC4
    UC1 --> REPO
    UC2 --> REPO
    UC3 --> REPO
    UC4 --> REPO
    UC4 --> HTTP
    UC4 --> CACHE
    UC4 --> MSG
    UC1 --> MSG
    MSG --> RABBIT[RabbitMQ]
    HTTP --> WIREMOCK[WireMock Antifraude]
    CACHE --> REDIS[Redis]
    JPA --> PG[(PostgreSQL)]
```

---

## 🔄 Fluxo Principal: Transferência Instantânea

```mermaid
sequenceDiagram
    participant C as Client
    participant API as TransferController
    participant IDEM as IdempotencyService (Redis)
    participant DB as PostgreSQL
    participant AF as AntifraudClient (WireMock)
    participant OUT as Outbox (PostgreSQL)
    participant POL as OutboxPublisher
    participant RMQ as RabbitMQ
    participant EMAIL as NotificationConsumer

    C->>API: POST /api/v1/transfers<br/>Authorization: Bearer JWT<br/>Idempotency-Key: UUID
    API->>IDEM: tryReserve(key) (SET NX atômico)
    alt Já concluída (cache)
        IDEM-->>API: CachedSuccess
        API-->>C: 200 OK (resposta cacheada)
    else Já falhada (cache)
        IDEM-->>API: CachedFailure
        API-->>C: erro original replayado (RFC 7807)
    else Em processamento (concorrente)
        IDEM-->>API: InProgress
        API-->>C: 409 Conflict + Retry-After: 1
    else Reservada por esta requisição
        API->>DB: SELECT payer, payee<br/>PESSIMISTIC_WRITE<br/>ORDER BY wallet_id ASC
        API->>API: Validate business rules<br/>• MERCHANT cannot send<br/>• No self-transfer<br/>• Sufficient balance
        API->>AF: POST /api/v1/authorize<br/>CircuitBreaker + Retry (Resilience4j)
        alt Antifraud DENIED (>R$ 10.000)
            AF-->>API: {authorized: false, reason: HIGH_RISK...}
            API->>DB: Save transfer FAILED
            API->>OUT: INSERT TransferFailedEvent (mesma transação)
            API-->>C: 422 Unprocessable Entity (RFC 7807)
        else Antifraud APPROVED
            AF-->>API: {authorized: true, transactionId, riskScore}
            API->>DB: DEBIT payer + CREDIT payee<br/>@Transactional (atomic)
            API->>DB: Save transfer COMPLETED
            API->>OUT: INSERT TransferCompletedEvent (mesma transação)
            API->>IDEM: storeResponse(key, token, response) após commit
            API-->>C: 200 OK TransferResponse
        end
        Note over API,OUT: COMMIT da transação de negócio
        POL->>OUT: claim (lock pessimista)
        POL->>RMQ: Publish (publisher confirms)
        RMQ->>EMAIL: Consume event → Send email<br/>Retry exponencial + DLQ
    end
```

---

## 📦 Camada de Domínio (Core)

### Entidades Ricas (Rich Domain Models)

| Entidade | Responsabilidades | Métodos de Domínio |
|---|---|---|
| `User` | Identidade, tipo (COMMON/MERCHANT), autenticação | `createCommonUser()`, `createMerchantUser()`, `deactivate()` |
| `Wallet` | Saldo, versionamento otimista, concorrência | `credit()`, `debit()`, `hasSufficientBalance()` |
| `Transfer` | Estado (PENDING→AUTHORIZED→COMPLETED/FAILED), idempotência | `markAuthorized()`, `markCompleted()`, `markFailed()` |

### Exceções de Domínio (Tipadas)

```java
// Exemplos - todas em domain/exception/
UserAlreadyExistsException      // 409 Conflict
InvalidDocumentException        // 400 Bad Request
InsufficientBalanceException    // 422 Unprocessable Entity
MerchantCannotSendException     // 403 Forbidden
SelfTransferNotAllowedException // 400 Bad Request
AntifraudRejectedException      // 422 + detalhes antifraude
AntifraudTimeoutException       // 504 Gateway Timeout
AntifraudUnavailableException   // 503 Service Unavailable
PayeeNotFoundException          // 404 Not Found
IdempotencyConflictException    // 409 Conflict + Retry-After: 1
```

### Eventos de Domínio

```java
// Gravados na outbox transacional (mesma transação de negócio)
// e publicados no RabbitMQ depois do commit, pelo OutboxPublisher.
TransferCompletedEvent  // destino: exchange instantpay.transfer.events / routing key transfer.completed
TransferFailedEvent     // destino: exchange instantpay.transfer.events / routing key transfer.failed
UserCreatedEvent        // destino: exchange instantpay.notification.events / routing key notification.email.send
```

---

## 🔌 Camada de Aplicação (Use Cases)

### Ports (Interfaces) - Dependency Inversion

```java
// Port In - Chamados pelos Controllers
CreateUserUseCase
LoginUseCase
DepositUseCase
TransferUseCase

// Port Out - Implementados na Infrastructure
UserRepository
WalletRepository
TransferRepository
AntifraudClientPort      // WireMock
EventPublisherPort       // RabbitMQ (publicação pós-commit pela outbox)
IdempotencyPort          // Redis
OutboxPort               // Outbox transacional (tabela outbox_events)
```

### TransferUseCase - O Caso de Uso Mais Complexo

```java
@Transactional(noRollbackFor = {AntifraudRejectedException, AntifraudTimeoutException, AntifraudUnavailableException})
public TransferResponse execute(TransferCommand cmd, String idemKey, UUID payerId) {
    // 1. Idempotência (Redis) - tryReserve / replay / conflito 409
    // 2. Buscar payer com lock (PESSIMISTIC_WRITE)
    // 3. Validar: MERCHANT block, active, self-transfer
    // 4. Buscar payee por documento
    // 5. Validar: payee active
    // 6. Locks ordenados por walletId (deadlock prevention)
    // 7. Validar saldo suficiente
    // 8. Criar Transfer PENDING
    // 9. Chamar Antifraud (CircuitBreaker + Retry)
    // 10. Se DENIED → markFailed + enqueue na outbox + throw (commit via noRollbackFor)
    // 11. Se APPROVED → debit + credit + markCompleted
    // 12. Gravar desfecho da idempotência após o commit
    // 13. Enfileirar o evento na outbox (mesma transação)
    // 14. Return response
}
```

---

## 🏗️ Camada de Infraestrutura (Adapters)

### Persistência (JPA + Flyway)

| Componente | Detalhes |
|---|---|
| **Flyway** | `V1__create_initial_schema.sql` (schema inicial), `V2__create_auth_sessions.sql` (`auth_sessions`/`refresh_tokens`), `V3__create_outbox_and_transfer_balances.sql` (`outbox_events` + saldos pós-transferência) |
| **Entities** | `UserEntity`, `WalletEntity`, `TransferEntity`, `OutboxEventEntity` (anotações JPA) |
| **Repositories** | Spring Data JPA + `@Lock(PESSIMISTIC_WRITE)` |
| **Mappers** | MapStruct: `UserMapper`, `WalletMapper`, `TransferMapper`, `OutboxEventMapper` |

### Segurança (JWT RS256)

```mermaid
graph LR
    A[Login] --> B[BCrypt validate]
    B --> C[JwtTokenProvider.generateAccessToken]
    C --> D[RS256 sign with PrivateKey]
    D --> E[Access Token 60min]
    C --> F[Refresh Token 30d]
    
    G[Request] --> H[JwtAuthenticationFilter]
    H --> I[Extract Bearer token]
    I --> J[Validate with PublicKey]
    J --> K[Load UserDetails]
    K --> L[SecurityContext]
```

- **Chaves RSA**: geradas automaticamente por `AutoKeyGenerator` nos profiles `local`/`test`; no profile `docker` as chaves devem ser montadas via secrets e são validadas pelo `docker-entrypoint.sh`
- **Algoritmo**: RS256 (assimetrico - mais seguro que HS256)
- **Stateless**: Nenhuma sessão no servidor

### Mensageria (RabbitMQ)

```mermaid
graph TB
    subgraph "Exchanges"
        EX1[instantpay.transfer.events<br/>topic]
        EX2[instantpay.notification.events<br/>topic]
        DLX[instantpay.dlx<br/>topic]
    end
    
    subgraph "Queues"
        Q1[transfer.completed]
        Q2[notification.email.send]
        DLQ1[transfer.completed.dlq]
        DLQ2[notification.email.send.dlq]
    end
    
    EX1 -->|transfer.completed| Q1
    EX1 -->|transfer.failed| Q1
    EX2 -->|notification.email.send| Q2
    DLX -->|transfer.completed.dlq| DLQ1
    DLX -->|notification.email.send.dlq| DLQ2
    
    Q1 -.->|x-dead-letter| DLX
    Q2 -.->|x-dead-letter| DLX
```

Não há fila intermediária de retry: o retry é feito pelo listener container do Spring AMQP
(`spring.rabbitmq.listener.simple.retry`: 5 tentativas). Ao esgotar, o `RejectAndDontRequeueRecoverer`
rejeita a mensagem sem requeue e o broker a encaminha para a DLQ da fila de origem.

> Toda a topologia acima (exchanges, filas, bindings e DLQs) é **declarada em código** por
> `RabbitMQConfig` (beans `Queue`/`Exchange`/`Binding` do Spring AMQP). Não há arquivo
> `definitions.json` de provisionamento no repositório: o broker é configurado pelo Compose
> (usuário/vhost) e a topologia é criada pela própria aplicação.

**Retry Policy (listener container):**
```
Attempt 1: immediate
Attempt 2: 2s
Attempt 3: 4s
Attempt 4: 8s
Attempt 5: 16s
→ DLQ after max retries
```

O `DeadLetterConsumer` consome as DLQs, registra log estruturado e incrementa a métrica
Prometheus `instantpay.notifications.dlq.messages`.

### Cache (Redis - Idempotência)

```java
// Chave: "idem:{uuid}" → Value: {state, token|response|failure} (JSON)
// TTL: 24 horas (configurável) para o desfecho; 5 min para a reserva PROCESSING
public interface IdempotencyPort {
    ReservationResult tryReserve(String key);                        // SET NX atômico
    void storeResponse(String key, String token, TransferResponse r); // CAS por token
    void storeFailure(String key, String token, Failure failure);     // CAS por token
    void release(String key, String token);                           // CAS por token
}
// ReservationResult = Acquired | InProgress | CachedSuccess | CachedFailure
```

Quando o cache expira, o fallback é o banco: `transfers.idempotency_key` é UNIQUE e a
transferência persistida permite reconstruir a resposta original.

### HTTP Client (Antifraude - WireMock)

```java
// Instanciado por RestClientConfig (RestClient.Builder)
@CircuitBreaker(name = "antifraud", fallbackMethod = "fallbackAuthorize")
@Retry(name = "antifraud")
public AntifraudResponse authorize(AntifraudRequest request) {
    // Timeout: 2s (configurável)
    // Circuit Breaker: 50% failure rate → OPEN → 30s → HALF_OPEN
    // Retry: 3 attempts, exponential backoff 500ms → 1s → 2s
}
```

**WireMock Mappings (simulação realista):**
| Arquivo | Cenário | Resposta |
|---|---|---|
| `antifraud-authorize-approved.json` | Valor ≤ R$ 10.000 | `authorized: true, riskScore: 10-30` |
| `antifraud-authorize-denied.json` | Valor > R$ 10.000 | `authorized: false, reason: HIGH_RISK_AMOUNT_EXCEEDS_LIMIT` |
| `antifraud-authorize-error.json` | Documento "ERROR_TEST" | HTTP 503 |
| `antifraud-authorize-timeout.json` | Documento "TIMEOUT_TEST" | Delay 5s + success |

---

## 📋 ADRs (Architecture Decision Records)

### ADR-001: Redis para Idempotência
**Status:** Accepted  
**Contexto:** Transferências financeiras exigem garantia de exactly-once.  
**Decisão:** Usar Redis com TTL 24h e reserva atômica (`SET NX`) para storing `Idempotency-Key → desfecho`, com token de reserva e compare-and-set (Lua) nas gravações, cache de sucesso **e** de falha, e fallback ao banco (`transfers.idempotency_key` UNIQUE) quando o cache expira.  
**Alternativas:** PostgreSQL (mais lento, lock contention), Memória (não persiste entre restarts).  
**Consequências:** Latência sub-ms, expiração automática, sem dupla execução concorrente (409 em `PROCESSING`).

### ADR-002: Ordenação de Locks por ID (Deadlock Prevention)
**Status:** Accepted  
**Contexto:** Transferências cruzadas simultâneas (A→B e B→A) causam deadlock clássico.  
**Decisão:** Sempre adquirir `PESSIMISTIC_WRITE` locks em ordem crescente de `walletId`.  
**Implementação:**
```java
UUID firstId = walletId1.compareTo(walletId2) < 0 ? walletId1 : walletId2;
UUID secondId = walletId1.compareTo(walletId2) < 0 ? walletId2 : walletId1;
```
**Consequências:** Eliminação matemática de deadlock circular, overhead negligível.

### ADR-003: Outbox Transacional com Publisher Confirms
**Status:** Accepted (substitui a antiga decisão de `@TransactionalEventListener`)  
**Contexto:** Publicar evento no RabbitMQ **após** o commit evita evento fantasma, mas `@TransactionalEventListener` perde o evento se o broker estiver fora do ar no momento da publicação.  
**Decisão:** Gravar o evento na tabela `outbox_events` dentro da transação de negócio (`Propagation.MANDATORY`) e publicar depois do commit por um poller agendado (`OutboxPublisher`), com claim por lock pessimista, publisher confirms e backoff exponencial até `app.outbox.max-attempts`.  
**Alternativas:** Publicar dentro da transação (risco de evento fantasma se rollback), `@TransactionalEventListener` (perde eventos se o broker estiver indisponível).  
**Consequências:** Eventos nunca perdidos nem publicados antes do commit; broker indisponível não afeta a transação de negócio.

### ADR-004: RabbitMQ com DLQ + Retry Exponencial (listener container)
**Status:** Accepted  
**Contexto:** Notificações de e-mail podem falhar temporariamente (MailHog down, rede).  
**Decisão:** Retry no listener container do Spring AMQP (`spring.rabbitmq.listener.simple.retry`, 5 tentativas). Ao esgotar, o `RejectAndDontRequeueRecoverer` rejeita a mensagem sem requeue e o broker a encaminha para a DLQ da fila de origem. Não há fila de retry intermediária.  
**Backoff:** 2s → 4s → 8s → 16s → 32s (exponencial).  
**Consequências:** Resiliência automática; o `DeadLetterConsumer` registra log estruturado e a métrica `instantpay.notifications.dlq.messages` a partir da DLQ.

### ADR-005: RFC 7807 (Problem Details) para Erros
**Status:** Accepted  
**Contexto:** APIs financeiras precisam de erros padronizados, machine-readable.  
**Decisão:** `GlobalExceptionHandler` mapeia todas as exceções para RFC 7807.  
**Formato:**
```json
{
  "type": "https://instantpay.core/errors/insufficient-balance",
  "title": "Insufficient Balance",
  "status": 422,
  "detail": "Saldo insuficiente. Saldo atual: 100.00, Valor solicitado: 200.00",
  "instance": "/api/v1/transfers",
  "trace_id": "correlation-id"
}
```

### ADR-006: JWT RS256 com Chaves RSA Auto-Geradas
**Status:** Accepted  
**Contexto:** Projeto open source deve rodar "plug-and-play" sem configuração manual em desenvolvimento.  
**Decisão:** `AutoKeyGenerator` gera chaves RSA 2048 bits automaticamente nos profiles `local`/`test`; no profile `docker` as chaves devem ser montadas via secrets e o `docker-entrypoint.sh` apenas as valida (falha de inicialização se ausentes ou inválidas).  
**Consequências:** Zero configuração manual em dev/test; em produção as chaves ficam sob controle do orquestrador.

### ADR-007: Virtual Threads (Java 21) para I/O Bound
**Status:** Accepted  
**Contexto:** Operações de I/O (HTTP antifraude, e-mail) beneficiam-se de threads leves.  
**Decisão:** `spring.threads.virtual.enabled=true` (application.yml) — habilita Virtual Threads no Tomcat e no executor de tarefas do Spring Boot. Não há `@Async` no projeto: o e-mail é enviado de forma **síncrona** dentro da thread do listener RabbitMQ, para que a exceção de envio dispare o retry/DLQ.  
**Consequências:** Escalabilidade massiva para I/O, sem pool de threads fixo.

---

## 🔗 Referências

- [Clean Architecture - Robert Martin](https://blog.cleancoder.com/uncle-bob/2012/08/13/the-clean-architecture.html)
- [Spring Modulith - Modularity](https://spring.io/projects/spring-modulith)
- [RFC 7807 - Problem Details](https://datatracker.ietf.org/doc/html/rfc7807)
- [Resilience4j Patterns](https://resilience4j.readme.io/)
- [Testcontainers Best Practices](https://java.testcontainers.org/)