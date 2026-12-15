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
        MSG[RabbitMQ<br/>EventPublisher<br/>NotificationConsumer]
        HTTP[RestClient + WireMock<br/>AntifraudClient]
        CACHE[Redis<br/>IdempotencyService]
        CONFIG[Spring Configs<br/>Profiles: local/docker/test]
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
    participant RMQ as RabbitMQ
    participant EMAIL as NotificationConsumer

    C->>API: POST /api/v1/transfers<br/>Authorization: Bearer JWT<br/>Idempotency-Key: UUID
    API->>IDEM: checkAndStore(key)
    alt Key exists (cached)
        IDEM-->>API: TransferResponse cached
        API-->>C: 200 OK (cached response)
    else Key not found
        API->>DB: SELECT payer, payee<br/>PESSIMISTIC_WRITE<br/>ORDER BY wallet_id ASC
        API->>API: Validate business rules<br/>• MERCHANT cannot send<br/>• No self-transfer<br/>• Sufficient balance
        API->>AF: POST /api/v1/authorize<br/>CircuitBreaker + Retry (Resilience4j)
        alt Antifraud DENIED (>R$ 10.000)
            AF-->>API: {authorized: false, reason: HIGH_RISK...}
            API->>DB: Save transfer FAILED
            API->>RMQ: Publish TransferFailedEvent
            API-->>C: 422 Unprocessable Entity (RFC 7807)
        else Antifraud APPROVED
            AF-->>API: {authorized: true, transactionId, riskScore}
            API->>DB: DEBIT payer + CREDIT payee<br/>@Transactional (atomic)
            API->>DB: Save transfer COMPLETED
            API->>IDEM: storeResponse(key, response) TTL 24h
            API->>RMQ: Publish TransferCompletedEvent<br/>@TransactionalEventListener(AFTER_COMMIT)
            RMQ->>EMAIL: Consume event → Send email<br/>Retry exponential + DLQ
            API-->>C: 200 OK TransferResponse
        end
    end
```

---

## 📦 Camada de Domínio (Core)

### Entidades Ricas (Rich Domain Models)

| Entidade | Responsabilidades | Métodos de Domínio |
|---|---|---|
| `User` | Identidade, tipo (COMMON/MERCHANT), autenticação | `canSendTransfers()`, `canReceiveTransfers()`, `createCommonUser()`, `createMerchantUser()` |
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
AntifraudUnavailableException   // 502 Bad Gateway
PayeeNotFoundException          // 404 Not Found
IdempotencyKeyAlreadyExistsException // 200 OK + cached response
```

### Eventos de Domínio

```java
// Publicados via ApplicationEventPublisher → RabbitMQ
TransferCompletedEvent  // AFTER_COMMIT - sucesso
TransferFailedEvent     // AFTER_COMMIT - falha
UserCreatedEvent        // Imediato - boas-vindas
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
EventPublisherPort       // RabbitMQ
IdempotencyPort          // Redis
NotificationPort         // Email (MailHog)
```

### TransferUseCase - O Caso de Uso Mais Complexo

```java
@Transactional
public TransferResponse execute(TransferCommand cmd, String idemKey, UUID payerId) {
    // 1. Idempotência (Redis)
    // 2. Buscar payer com lock (PESSIMISTIC_WRITE)
    // 3. Validar: MERCHANT block, active, self-transfer
    // 4. Buscar payee por documento
    // 5. Validar: payee active
    // 6. Locks ordenados por walletId (deadlock prevention)
    // 7. Validar saldo suficiente
    // 8. Criar Transfer PENDING
    // 9. Chamar Antifraud (CircuitBreaker + Retry)
    // 10. Se DENIED → markFailed + publish event + throw
    // 11. Se APPROVED → debit + credit + markCompleted
    // 12. Store idempotency response
    // 13. Publish internal event for AFTER_COMMIT
    // 14. Return response
}
```

---

## 🏗️ Camada de Infraestrutura (Adapters)

### Persistência (JPA + Flyway)

| Componente | Detalhes |
|---|---|
| **Flyway** | `V1__create_initial_schema.sql` - schema completo com constraints, indexes, triggers |
| **Entities** | `UserEntity`, `WalletEntity`, `TransferEntity` (anotações JPA) |
| **Repositories** | Spring Data JPA + `@Lock(PESSIMISTIC_WRITE)` |
| **Mappers** | MapStruct: `UserMapper`, `WalletMapper`, `TransferMapper` |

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

- **Chaves RSA**: Geradas automaticamente (`AutoKeyGenerator` + `docker-entrypoint.sh`)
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
        RQ[notification.email.send.retry<br/>TTL 30s]
        DLQ1[transfer.completed.dlq]
        DLQ2[notification.email.send.dlq]
    end
    
    EX1 -->|transfer.completed| Q1
    EX1 -->|transfer.failed| Q1
    EX2 -->|notification.email.send| Q2
    EX2 -->|notification.email.send.retry| RQ
    DLX -->|transfer.completed.dlq| DLQ1
    DLX -->|notification.email.send.dlq| DLQ2
    
    Q1 -.->|x-dead-letter| DLX
    Q2 -.->|x-dead-letter| DLX
    RQ -.->|x-dead-letter + TTL| EX2
```

**Retry Policy (NotificationConsumer):**
```
Attempt 1: immediate
Attempt 2: 2s
Attempt 3: 4s
Attempt 4: 8s
Attempt 5: 16s
→ DLQ after max retries
```

### Cache (Redis - Idempotência)

```java
// Chave: "idem:{uuid}" → Value: TransferResponse (JSON)
// TTL: 24 horas (configurável)
public interface IdempotencyPort {
    TransferResponse checkAndStore(String key);  // GET + SET if absent
    void storeResponse(String key, TransferResponse response);  // SET with TTL
    void remove(String key);
}
```

### HTTP Client (Antifraude - WireMock)

```java
@RestClient
@CircuitBreaker(name = "antifraud")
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
**Decisão:** Usar Redis com TTL 24h para armazenar `Idempotency-Key → TransferResponse`.  
**Alternativas:** PostgreSQL (mais lento, lock contention), Memória (não persiste entre restarts).  
**Consequências:** Latência sub-ms, expiração automática, simples key-value.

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

### ADR-003: @TransactionalEventListener (After-Commit Events)
**Status:** Accepted  
**Contexto:** Publicar evento no RabbitMQ **após** commit garante consistência.  
**Decisão:** Usar `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` para eventos de transferência.  
**Alternativas:** Publicar dentro da transação (risco de evento fantasma se rollback), Outbox table (mais complexo).  
**Consequências:** Evento só publicado se transação commitar, simples e nativo do Spring.

### ADR-004: RabbitMQ com DLQ + Retry Exponencial
**Status:** Accepted  
**Contexto:** Notificações de e-mail podem falhar temporariamente (MailHog down, rede).  
**Decisão:** Queue principal → Retry Queue (TTL 30s) → DLQ após 5 tentativas.  
**Backoff:** 2s → 4s → 8s → 16s → 32s (exponencial).  
**Consequências:** Resiliência automática, DLQ permite inspeção/reprocessamento manual.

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
**Contexto:** Projeto open source deve rodar "plug-and-play" sem configuração manual.  
**Decisão:** `AutoKeyGenerator` (profile local/docker) + `docker-entrypoint.sh` geram chaves RSA 2048 bits automaticamente se não existirem.  
**Consequências:** Zero configuração manual, chaves incluídas no container, seguro para dev/test.

### ADR-007: Virtual Threads (Java 21) para I/O Bound
**Status:** Accepted  
**Contexto:** Operações assíncronas (e-mail, HTTP antifraude) beneficiam-se de threads leves.  
**Decisão:** `@Async("virtualThreadExecutor")` + `Executors.newVirtualThreadPerTaskExecutor()` + `spring.threads.virtual.enabled=true`.  
**Consequências:** Escalabilidade massiva para I/O, sem pool de threads fixo.

---

## 🔗 Referências

- [Clean Architecture - Robert Martin](https://blog.cleancoder.com/uncle-bob/2012/08/13/the-clean-architecture.html)
- [Spring Modulith - Modularity](https://spring.io/projects/spring-modulith)
- [RFC 7807 - Problem Details](https://datatracker.ietf.org/doc/html/rfc7807)
- [Resilience4j Patterns](https://resilience4j.readme.io/)
- [Testcontainers Best Practices](https://java.testcontainers.org/)