# Setup e Configuração do InstantPay Core

> Guia completo de instalação, variáveis de ambiente, perfis Spring e portas dos serviços.

---

## 🚀 Quick Start (3 Comandos)

```bash
# 1. Clone e entre no diretório
git clone https://github.com/seu-usuario/instantpay-core.git
cd instantpay-core

# 2. Crie o arquivo de ambiente (senhas do Postgres e RabbitMQ)
cp .env.example .env

# 3. Suba tudo (as chaves RSA são montadas a partir de ./keys)
docker-compose up -d --build
```

> O `docker-compose` **falha na inicialização** se `POSTGRES_PASSWORD` ou `RABBITMQ_PASSWORD`
> não estiverem definidas (sintaxe `${VAR:?mensagem}`). Edite o `.env` conforme necessário —
> o arquivo é ignorado pelo Git.

**Pronto!** Acesse:
- 📚 **Swagger UI:** http://localhost:8080/api/swagger-ui.html
- 📧 **MailHog:** http://localhost:8025
- 🐰 **RabbitMQ Management:** http://localhost:15672 (instantpay / senha definida em `RABBITMQ_PASSWORD`)
- 🔧 **WireMock Admin:** http://localhost:8089/__admin
- 📊 **Actuator Health:** http://localhost:8080/api/actuator/health

---

## 🐳 Execução com Docker (Recomendado)

### Pré-requisitos
- Docker Engine 24+
- Docker Compose v2+ (plugin `docker compose`)

### Variáveis obrigatórias

O Compose exige as variáveis abaixo (via `.env`, copie de `.env.example`):

| Variável | Uso |
|---|---|
| `POSTGRES_PASSWORD` | Senha do PostgreSQL (usuário `instantpay`) |
| `RABBITMQ_PASSWORD` | Senha do RabbitMQ (usuário `instantpay`, vhost `instantpay`) |

Nenhuma senha está versionada no repositório: `docker compose config` falha com
`POSTGRES_PASSWORD is required` (ou `RABBITMQ_PASSWORD is required`) se alguma faltar.

> A topologia do RabbitMQ (exchanges, filas, bindings e DLQs) é declarada pela própria
> aplicação em `RabbitMQConfig` — não há arquivo de definitions para provisionar.

### Serviços Iniciados

| Serviço | Container | Porta Host | Porta Container | Healthcheck |
|---|---|---|---|---|
| **App** | instantpay-app | 8080 | 8080 | `/api/actuator/health/liveness` |
| **PostgreSQL** | instantpay-postgres | 5432 | 5432 | `pg_isready` |
| **Redis** | instantpay-redis | 6379 | 6379 | `redis-cli ping` |
| **RabbitMQ** | instantpay-rabbitmq | 5672, 15672 | 5672, 15672 | `rabbitmq-diagnostics` |
| **WireMock** | instantpay-wiremock | 8089 | 8080 | `/__admin/health` |
| **MailHog** | instantpay-mailhog | 1025, 8025 | 1025, 8025 | - |

### Volumes Persistentes

```yaml
volumes:
  instantpay-postgres-data:   # Dados do PostgreSQL
  instantpay-redis-data:      # Dados do Redis
  instantpay-rabbitmq-data:   # Dados do RabbitMQ
```

### Logs da Aplicação

```bash
# Ver logs em tempo real
docker-compose logs -f app

# Ver logs de um serviço específico
docker-compose logs -f postgres
docker-compose logs -f rabbitmq
```

### Parar e Limpar

```bash
# Para containers (mantém volumes)
docker-compose down

# Para containers E remove volumes (CUIDADO: perde dados)
docker-compose down -v

# Rebuild completo
docker-compose down -v && docker-compose up -d --build
```

---

## 💻 Execução Local (Sem Docker) - Desenvolvimento

### Pré-requisitos
- Java 21 (Temurin/OpenJDK)
- Maven 3.9+ (ou use o `./mvnw`)
- Redis 7 local
- RabbitMQ 3.13 local
- WireMock 3.5.4 local (opcional - pode usar o do Docker)

> No profile `local` o banco é **H2 em memória** (`jdbc:h2:mem:testdb`, `ddl-auto=create-drop`,
> Flyway desabilitado) — não é necessário instalar PostgreSQL. PostgreSQL é obrigatório
> para o profile `docker` e para a base de produção.

### 1. Banco de Dados (PostgreSQL — apenas para Docker/produção)

```bash
# Criar database e usuário
psql -U postgres -c "CREATE DATABASE instantpay;"
psql -U postgres -c "CREATE USER instantpay WITH ENCRYPTED PASSWORD 'instantpay';"
psql -U postgres -c "GRANT ALL PRIVILEGES ON DATABASE instantpay TO instantpay;"

# Rodar migrações Flyway (opcional - app faz na inicialização)
./mvnw flyway:migrate
```

### 2. Redis

```bash
# Iniciar Redis local (porta 6379 padrão)
redis-server
```

### 3. RabbitMQ

```bash
# Iniciar RabbitMQ com management plugin
rabbitmq-server

# Ou via Docker apenas para RabbitMQ
docker run -d --name rabbitmq-local \
  -p 5672:5672 -p 15672:15672 \
  -e RABBITMQ_DEFAULT_USER=instantpay \
  -e RABBITMQ_DEFAULT_PASS=instantpay \
  rabbitmq:3.13-management-alpine
```

### 3. WireMock (Antifraude)

```bash
# Opção A: Docker (recomendado)
docker run -d --name wiremock-local \
  -p 8089:8080 \
  -v $(pwd)/src/main/resources/wiremock:/home/wiremock \
  wiremock/wiremock:3.5.4 \
  --port 8080 --root-dir /home/wiremock --global-response-templating --verbose

# Opção B: JAR standalone
java -jar wiremock-standalone-3.5.4.jar --port 8089 --root-dir ./src/main/resources/wiremock
```

### 4. MailHog (E-mail)

```bash
# Docker
docker run -d --name mailhog-local \
  -p 1025:1025 -p 8025:8025 \
  mailhog/mailhog:v1.0.1
```

### 5. Build e Execução da Aplicação

```bash
# Build
./mvnw clean package -DskipTests

# Run com profile local (H2 em memória; chaves RSA geradas automaticamente)
java -jar target/instantpay-core-*.jar \
  --spring.profiles.active=local
```

---

## ⚙️ Variáveis de Ambiente

### Aplicação (App)

> Valores abaixo: **padrão do código** (`application.yml`) e **valor usado pelo Docker Compose**.

| Variável | Padrão do código | Docker Compose | Descrição |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | `docker` | Profiles disponíveis: `local`, `docker`, `test`, `unit-test` |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/instantpay` | `jdbc:postgresql://postgres:5432/instantpay` | JDBC URL do PostgreSQL (profile `local` usa H2) |
| `SPRING_DATASOURCE_USERNAME` | `instantpay` | `instantpay` | Usuário do banco |
| `SPRING_DATASOURCE_PASSWORD` | `instantpay` | `${POSTGRES_PASSWORD}` | Senha do banco |
| `SPRING_DATA_REDIS_HOST` | `localhost` | `redis` | Host do Redis |
| `SPRING_DATA_REDIS_PORT` | `6379` | `6379` | Porta do Redis |
| `SPRING_RABBITMQ_HOST` | `localhost` | `rabbitmq` | Host do RabbitMQ |
| `SPRING_RABBITMQ_PORT` | `5672` | `5672` | Porta AMQP |
| `SPRING_RABBITMQ_USERNAME` | `instantpay` | `instantpay` | Usuário RabbitMQ |
| `SPRING_RABBITMQ_PASSWORD` | `instantpay` | `${RABBITMQ_PASSWORD}` | Senha RabbitMQ |
| `SPRING_RABBITMQ_VIRTUAL_HOST` | `instantpay` | `instantpay` | Virtual host |
| `SPRING_MAIL_HOST` | `localhost` | `mailhog` | Host SMTP (MailHog) |
| `SPRING_MAIL_PORT` | `1025` | `1025` | Porta SMTP |
| `APP_ANTIFRAUD_BASE_URL` | `http://localhost:8089` | `http://wiremock:8080` | Base URL do WireMock |
| `APP_ANTIFRAUD_TIMEOUT_MS` | `2000` | `2000` | Timeout HTTP para antifraude |
| `APP_JWT_PRIVATE_KEY_PATH` | `keys/private.pem` | `/run/secrets/jwt_private_key` | Caminho chave privada RSA |
| `APP_JWT_PUBLIC_KEY_PATH` | `keys/public.pem` | `/run/secrets/jwt_public_key` | Caminho chave pública RSA |

### Perfis Spring

#### `local` (Desenvolvimento Local — padrão)
```yaml
# application-local.yml
spring:
  datasource:
    url: jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
    driver-class-name: org.h2.Driver
  jpa:
    hibernate:
      ddl-auto: create-drop
    show-sql: true
  flyway:
    enabled: false
  data:
    redis:
      host: localhost
  rabbitmq:
    host: localhost
    virtual-host: /
    username: guest
    password: guest
  mail:
    host: localhost
    port: 1025
app:
  antifraud:
    base-url: http://localhost:8089
  jwt:
    private-key-path: keys/private.pem
    public-key-path: keys/public.pem
```

#### `docker` (Produção/Docker Compose)
```yaml
# application-docker.yml (ativado pelo docker-compose)
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/instantpay
    hikari:
      maximum-pool-size: 30
  data:
    redis:
      host: redis
  rabbitmq:
    host: rabbitmq
  mail:
    host: mailhog
app:
  antifraud:
    base-url: http://wiremock:8080
```

#### `test` (Testes de Integração — Testcontainers)
```yaml
# application-test.yml
spring:
  datasource:
    url: jdbc:tc:postgresql:16:///instantpay  # Testcontainers JDBC URL
  jpa:
    hibernate:
      ddl-auto: validate
  flyway:
    enabled: true
app:
  antifraud:
    base-url: http://localhost:8089
    timeout-ms: 1000
  idempotency:
    ttl-hours: 1  # TTL menor para testes
```

> O `TestcontainersConfig` sobe PostgreSQL, Redis, RabbitMQ, WireMock e MailHog e injeta as
> URLs/portas reais via `@DynamicPropertySource` — os hosts `localhost` do YAML são apenas
> o valor inicial e são sobrescritos em tempo de execução.

#### `unit-test` (Testes Unitários)
```yaml
# application-unit-test.yml
spring:
  datasource:
    url: jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
  jpa:
    hibernate:
      ddl-auto: create-drop
  flyway:
    enabled: false
  rabbitmq:
    listener:
      simple:
        auto-startup: false   # testes unitários não precisam de broker
```

> Os listeners do RabbitMQ ficam **desligados** neste profile: os testes unitários não
> dependem de broker e, com um RabbitMQ local em execução (credenciais diferentes), a
> autenticação falharia de forma fatal no startup do container de listener.
> Para os testes de integração use o profile `test` (Testcontainers).

---

## 🔐 Geração de Chaves RSA (JWT)

### Automática (Profiles `local` e `test`)

O `AutoKeyGenerator` (Spring Bean, profiles `local`/`test`) gera as chaves automaticamente
quando elas ainda não existem:

```java
@PostConstruct
public void generateKeysIfMissing() {
    // Gera chaves via KeyPairGenerator se os arquivos não existirem
    // Salva em formato PKCS#8 (private) e X.509 (public)
}
```

### Docker (validação de secrets montados)

No profile `docker` as chaves **não são geradas pela aplicação**: devem ser montadas
(via Docker secrets, no Compose em `/run/secrets/jwt_private_key` e
`/run/secrets/jwt_public_key`). O `docker-entrypoint.sh` apenas as valida e aborta a
inicialização se estiverem ausentes ou inválidas.

### Manual (Se Necessário)

```bash
# Gerar par de chaves RSA 2048 bits
mkdir -p keys
openssl genrsa -out keys/private.pem 2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem

# Verificar
openssl rsa -in keys/private.pem -check -noout
openssl rsa -in keys/private.pem -pubout -outform PEM | openssl rsa -pubin -noout
```

### Formato das Chaves

**Private Key (PKCS#8):**
```
-----BEGIN PRIVATE KEY-----
MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQD...
-----END PRIVATE KEY-----
```

**Public Key (X.509):**
```
-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA...
-----END PUBLIC KEY-----
```

---

## 🔌 Portas dos Serviços

| Serviço | Porta | Protocolo | Uso |
|---|---|---|---|
| **App HTTP** | 8080 | HTTP/1.1 | REST API (`/api/v1/**`) e Actuator (`/api/actuator/**`) |
| **PostgreSQL** | 5432 | TCP | Database |
| **Redis** | 6379 | TCP | Cache/Idempotência |
| **RabbitMQ AMQP** | 5672 | AMQP 0.9.1 | Mensageria |
| **RabbitMQ Management** | 15672 | HTTP | UI Management |
| **WireMock** | 8089 | HTTP | Mock Antifraude |
| **MailHog SMTP** | 1025 | SMTP | Recebimento e-mail |
| **MailHog UI** | 8025 | HTTP | Visualização e-mails |

---

## 🐛 Troubleshooting Comum

### App não inicia - "Connection refused" PostgreSQL
```bash
# Verificar se postgres container está healthy
docker-compose ps postgres

# Ver logs
docker-compose logs postgres

# Aguardar healthcheck (pode levar 30s na primeira vez)
```

### Erro "Invalid key spec" / "Could not load JWT keys"
```bash
# Verificar se os secrets foram montados no container
docker-compose exec app ls -la /run/secrets/

# As chaves NÃO são geradas dentro do container: gere-as no host e recrie o container
mkdir -p keys
openssl genrsa -out keys/private.pem 2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem
docker-compose up -d --force-recreate app
```

### RabbitMQ - "Connection refused" ou "ACCESS_REFUSED"
```bash
# Verificar credenciais: usuário instantpay / vhost instantpay /
# senha = valor de RABBITMQ_PASSWORD no .env
cat .env

# Ver logs
docker-compose logs rabbitmq

# Acessar management UI para diagnosticar
# http://localhost:15672 (instantpay / senha do .env)
```

### WireMock - "404 Not Found" no antifraude
```bash
# Verificar se mappings foram montados
docker-compose exec wiremock ls -la /home/wiremock/mappings/

# Ver admin UI
# http://localhost:8089/__admin
```

### Testes falham - "Could not start container"
```bash
# Testcontainers precisa de Docker daemon acessível
# Linux: sudo usermod -aG docker $USER
# Windows/Mac: Docker Desktop rodando

# Ryuk (cleanup) pode ser desabilitado:
export TESTCONTAINERS_RYUK_DISABLED=true
```

---

## 📝 Checklist de Validação Pós-Deploy

- [ ] `docker-compose ps` → Todos os 6 containers `Up (healthy)`
- [ ] `curl http://localhost:8080/api/actuator/health` → `{"status":"UP"}`
- [ ] Swagger UI carrega: http://localhost:8080/api/swagger-ui.html
- [ ] MailHog UI carrega: http://localhost:8025
- [ ] RabbitMQ Management: http://localhost:15672 (login: instantpay / senha do `.env`)
- [ ] WireMock Admin: http://localhost:8089/__admin
- [ ] POST `/api/v1/users` cria usuário COMMON e MERCHANT
- [ ] POST `/api/v1/auth/login` retorna JWT
- [ ] POST `/api/v1/wallets/deposit` com JWT funciona
- [ ] POST `/api/v1/transfers` com JWT + Idempotency-Key funciona
- [ ] Transferência > R$ 10.000 retorna 422 (antifraud rejected)
- [ ] E-mail aparece no MailHog após transferência