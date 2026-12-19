# InstantPay Core ⚡

[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.2-brightgreen?logo=springboot)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue?logo=postgresql)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-7-red?logo=redis)](https://redis.io/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13-orange?logo=rabbitmq)](https://www.rabbitmq.com/)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Build](https://img.shields.io/badge/build-passing-brightgreen)](https://github.com/seu-usuario/instantpay-core/actions)

> **Motor de Pagamentos Instantâneos e Carteira Digital (estilo Pix)** — Arquitetura de nível produção, 100% autocontida, pronta para rodar com **um comando**.

---

## 🎯 O Problema Real que Resolvemos

Sistemas financeiros modernos enfrentam **quatro desafios simultâneos** que a maioria dos projetos de portfólio ignora:

| Desafio | Solução InstantPay Core |
|---|---|
| **Concorrência & Consistência** | Transferências simultâneas da mesma conta sem race conditions, com **Pessimistic Locking ordenado por ID** (eliminação matemática de deadlocks) + versionamento otimista |
| **Exactly-Once Semantics** | **Idempotência distribuída** via Redis (TTL 24h) — reserva atômica `SET NX`: sucesso/falha cacheados, requisição concorrente → 409, cache expirado → fallback ao banco (`idempotency_key` UNIQUE) |
| **Resiliência a Falhas Externas** | **Circuit Breaker + Retry Exponencial** (Resilience4j) no antifraude — timeout 2s, 50% failure rate → OPEN → 30s → HALF_OPEN |
| **Assincronismo Confiável** | **Outbox transacional** (evento gravado na transação de negócio, publicado após o commit pelo poller) + RabbitMQ com **DLQ + Retry Exponencial** no listener (2s→32s) |

---

## 🏆 Destaques de Engenharia

| Recurso | Implementação | Por que Importa |
|---|---|---|
| **Zero-Downtime Locks** | `PESSIMISTIC_WRITE` ordenado por `walletId.compareTo()` | Elimina deadlocks circulares em transferências cruzadas A↔B |
| **Idempotência Real** | Redis `SET NX` (reserva atômica) + cache de sucesso/falha + TTL 24h | Garante exactly-once em rede instável, retries de cliente |
| **Circuit Breaker** | Resilience4j: sliding window 10, 50% threshold | Protege antifraude de cascata de falhas |
| **Virtual Threads (Java 21)** | `spring.threads.virtual.enabled=true` | 10k+ requisições I/O concorrentes sem pool exhaustion |
| **JWT RS256** | `AutoKeyGenerator` (local/test) + `docker-entrypoint.sh` (validação) | Chaves RSA 2048 bits geradas automaticamente em `local`/`test`; em Docker, montadas via secrets e validadas na inicialização |
| **RFC 7807 Errors** | `GlobalExceptionHandler` tipado por exceção de domínio | Erros machine-readable + human-readable, padronizados |
| **Testcontainers Reais** | PostgreSQL, Redis, RabbitMQ, WireMock, MailHog em testes | Confiança de produção no CI/CD |

---

## 🏗️ Arquitetura (Clean + Package-by-Feature)

```mermaid
graph TB
    subgraph "Presentation"
        CTRL[Controllers REST]
        DTO[DTOs + Validation]
        ADV[RFC 7807 Handler]
        DOC[OpenAPI 3]
    end
    
    subgraph "Application"
        UC[Use Cases<br/>CreateUser, Login,<br/>Deposit, Transfer]
        PI[Ports In]
        PO[Ports Out]
    end
    
    subgraph "Domain"
        ENT[Entities<br/>User, Wallet, Transfer]
        EVT[Domain Events]
        EXC[Typed Exceptions]
        REPO[Repository Interfaces]
    end
    
    subgraph "Infrastructure"
        JPA[JPA + MapStruct]
        SEC[JWT RS256]
        MSG[RabbitMQ Publisher/Consumer]
        HTTP[RestClient + WireMock]
        CACHE[Redis Idempotency]
    end
    
    CTRL --> UC
    UC --> REPO
    UC --> HTTP
    UC --> CACHE
    UC --> MSG
    MSG --> RABBIT[RabbitMQ]
    HTTP --> WIREMOCK
    CACHE --> REDIS
    JPA --> PG[(PostgreSQL)]
```

---

## 🚀 Quick Start — 3 Comandos

```bash
# 1. Clone
git clone https://github.com/seu-usuario/instantpay-core.git
cd instantpay-core

# 2. Crie o arquivo de ambiente (senhas do Postgres e RabbitMQ)
cp .env.example .env

# 3. Tudo sobe (as chaves RSA são montadas a partir de ./keys)
docker-compose up -d --build
```

> Sem `.env` o Compose falha com `POSTGRES_PASSWORD is required` /
> `RABBITMQ_PASSWORD is required` — nenhuma senha está versionada no repositório.

| Serviço | URL | Credenciais |
|---|---|---|
| 📚 **Swagger UI** | http://localhost:8080/api/swagger-ui.html | — |
| 📧 **MailHog (E-mails)** | http://localhost:8025 | — |
| 🐰 **RabbitMQ Management** | http://localhost:15672 | instantpay / `RABBITMQ_PASSWORD` |
| 🔧 **WireMock Admin** | http://localhost:8089/__admin | — |
| 📊 **Actuator Health** | http://localhost:8080/api/actuator/health | — |
| 📈 **Prometheus** | http://localhost:8080/api/actuator/prometheus | — |

---

## 🧪 Testando o Fluxo Completo (30 segundos)

```bash
# 1. Criar usuário COMUM (Pessoa Física)
curl -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678901","email":"joao@test.com","fullName":"João Silva","password":"Senha@123"}'

# 2. Criar usuário MERCHANT (Lojista)
curl -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678000195","email":"loja@test.com","fullName":"Loja do João","password":"Senha@123"}'

# 3. Login (pegar access_token)
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678901","password":"Senha@123"}' | jq -r .accessToken)

# 4. Depositar R$ 5.000
curl -X POST http://localhost:8080/api/v1/wallets/deposit \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"amount":5000,"description":"Depósito inicial"}'

# 5. Transferência APROVADA (≤ R$ 10.000)
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":1000,"description":"Compra aprovada"}'

# 6. Transferência NEGADA (> R$ 10.000 - antifraude bloqueia)
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":15000,"description":"Valor alto negado"}'

# 7. Ver e-mail no MailHog → http://localhost:8025
```

---

## 📚 Documentação Técnica Modular

| Guia | Descrição |
|---|---|
| 📐 **[ARCHITECTURE.md](docs/ARCHITECTURE.md)** | Clean Architecture, diagramas Mermaid, 7 ADRs (Redis, Locks, Events, DLQ, RFC 7807, JWT, Virtual Threads) |
| ⚙️ **[SETUP_AND_CONFIG.md](docs/SETUP_AND_CONFIG.md)** | Instalação local/Docker, variáveis de ambiente, perfis Spring, geração RSA, troubleshooting |
| 📋 **[API_REFERENCE.md](docs/API_REFERENCE.md)** | Todos endpoints, headers, payloads JSON, tabela completa RFC 7807, exemplos cURL |
| 🧪 **[TESTING_AND_OBSERVABILITY.md](docs/TESTING_AND_OBSERVABILITY.md)** | Testes unitários (Mockito), integração (Testcontainers), concorrência (Virtual Threads), logs, métricas Prometheus, RabbitMQ, WireMock |

---

## 🧪 Qualidade Assegurada

```bash
# Testes unitários (Mockito - 91 testes, Testcontainers excluídos)
./mvnw clean test

# Testes de integração (Testcontainers - PostgreSQL, Redis, RabbitMQ, WireMock, MailHog reais)
./mvnw verify -DskipITs=false

# Teste de concorrência real: 10 Virtual Threads simultâneas
./mvnw verify -DskipITs=false -Dit.test=FullFlowIntegrationTest#shouldHandleConcurrentTransfersWithPessimisticLocking
```

**Cobertura de Cenários Críticos:**
| Cenário | Unit | Integration |
|---|---|---|
| Transferência aprovada (≤R$ 10k) | ✅ | ✅ |
| Transferência negada (>R$ 10k) | ✅ | ✅ |
| Idempotência (Redis cache) | ✅ | ✅ |
| MERCHANT bloqueado | ✅ | ✅ |
| Auto-transferência | ✅ | ✅ |
| Saldo insuficiente | ✅ | ✅ |
| Antifraude timeout | ✅ | ✅ |
| Circuit Breaker OPEN | ✅ | ✅ |
| **Deadlock prevention (locks ordenados)** | ✅ | ✅ |
| **Concorrência 10 threads (saldo nunca negativo)** | — | ✅ |

---

## 🛠️ Stack Tecnológica

| Camada | Tecnologia |
|---|---|
| **Language** | Java 21 (Virtual Threads, Records, Pattern Matching) |
| **Framework** | Spring Boot 3.3 (Web, Data JPA, Security, Actuator, AMQP, Mail, Validation) |
| **Database** | PostgreSQL 16 + Flyway (schema versionado) |
| **Cache** | Redis 7 (Idempotência TTL 24h) |
| **Messaging** | RabbitMQ 3.13 (Topic Exchanges, DLQ, Retry Exponencial) |
| **Mock External API** | WireMock 3.5.4 (Antifraude: aprova ≤10k, nega >10k) |
| **Email Testing** | MailHog (SMTP + Web UI) |
| **Security** | Spring Security + JWT RS256 (chaves RSA auto-geradas em local/test) |
| **API Docs** | SpringDoc OpenAPI 3 (Swagger UI) |
| **Resilience** | Resilience4j (CircuitBreaker, Retry) |
| **Testing** | JUnit 5, Mockito, Testcontainers, AssertJ |
| **Mapping** | MapStruct 1.5 |
| **Logging** | Logback (console/arquivo) + MDC Correlation ID |

---

## 📁 Estrutura do Projeto

```
instantpay-core/
├── docs/                      # Documentação modular
│   ├── ARCHITECTURE.md
│   ├── SETUP_AND_CONFIG.md
│   ├── API_REFERENCE.md
│   └── TESTING_AND_OBSERVABILITY.md
├── docker-compose.yml         # 6 serviços (App, PG, Redis, RMQ, WireMock, MailHog)
├── Dockerfile                 # Multi-stage, Virtual Threads, entrypoint RSA
├── docker-entrypoint.sh       # Valida as chaves RSA montadas no container
├── pom.xml                    # Dependências + plugins (compiler, surefire, failsafe, boot)
├── src/
│   ├── main/java/com/instantpay/core/
│   │   ├── domain/            # Entidades, Events, Exceptions, Repository Interfaces
│   │   ├── application/       # Use Cases, Ports In/Out, DTOs
│   │   ├── infrastructure/    # JPA, Security, Messaging, HTTP, Cache, Config
│   │   └── presentation/      # Controllers, DTOs, RFC 7807 Advice, OpenAPI
│   └── test/                  # Unit (Mockito) + Integration (Testcontainers)
└── .github/workflows/ci.yml   # CI/CD: build, test (unit + integração), docker, security scan
```

---

## 🤝 Contribuindo

```bash
# 1. Fork & Clone
git clone https://github.com/seu-usuario/instantpay-core.git

# 2. Branch
git checkout -b feat/nova-funcionalidade

# 3. Commit (Conventional Commits)
git commit -m 'feat: adiciona nova funcionalidade'

# 4. Push & PR
git push origin feat/nova-funcionalidade
```

---

## 📄 Licença

**MIT License** — Use, modifique, distribua livremente. Veja [LICENSE](LICENSE).

---

## 👨‍💻 Autor

**InstantPay Team** — Projeto de portfólio demonstrando arquitetura de sistemas financeiros de alta disponibilidade com Java 21 + Spring Boot 3.

> ⭐ **Se este projeto demonstrou valor para você, deixe uma estrela no GitHub!**