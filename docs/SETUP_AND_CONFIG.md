# Setup e Configuração do InstantPay Core

> Guia completo de instalação, variáveis de ambiente, perfis Spring e portas dos serviços.

---

## 🚀 Quick Start (2 Comandos)

```bash
# 1. Clone e entre no diretório
git clone https://github.com/seu-usuario/instantpay-core.git
cd instantpay-core

# 2. Suba tudo (chaves RSA geradas automaticamente)
docker-compose up -d --build
```

**Pronto!** Acesse:
- 📚 **Swagger UI:** http://localhost:8080/api/swagger-ui.html
- 📧 **MailHog:** http://localhost:8025
- 🐰 **RabbitMQ Management:** http://localhost:15672 (instantpay/instantpay)
- 🔧 **WireMock Admin:** http://localhost:8089/__admin
- 📊 **Actuator Health:** http://localhost:8080/api/actuator/health

---

## 🐳 Execução com Docker (Recomendado)

### Pré-requisitos
- Docker Engine 24+
- Docker Compose v2+ (plugin `docker compose`)

### Serviços Iniciados

| Serviço | Container | Porta Host | Porta Container | Healthcheck |
|---|---|---|---|---|
| **App** | instantpay-app | 8080, 9090 | 8080, 9090 | `/actuator/health/liveness` |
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
- Maven 3.9+
- PostgreSQL 16 local
- Redis 7 local
- RabbitMQ 3.13 local
- WireMock 3.5.4 local (opcional - pode usar o do Docker)

### 1. Banco de Dados (PostgreSQL)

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
# Gerar chaves RSA (necessário para JWT)
mkdir -p keys
openssl genrsa -out keys/private.pem 2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem

# Build
./mvnw clean package -DskipTests

# Run com profile local
java -jar target/instantpay-core-*.jar \
  --spring.profiles.active=local
```

---

## ⚙️ Variáveis de Ambiente

### Aplicação (App)

| Variável | Padrão | Descrição |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `docker` | Profiles ativos: `local`, `docker`, `test` |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://postgres:5432/instantpay` | JDBC URL do PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | `instantpay` | Usuário do banco |
| `SPRING_DATASOURCE_PASSWORD` | `instantpay` | Senha do banco |
| `SPRING_DATA_REDIS_HOST` | `redis` | Host do Redis |
| `SPRING_DATA_REDIS_PORT` | `6379` | Porta do Redis |
| `SPRING_RABBITMQ_HOST` | `rabbitmq` | Host do RabbitMQ |
| `SPRING_RABBITMQ_PORT` | `5672` | Porta AMQP |
| `SPRING_RABBITMQ_USERNAME` | `instantpay` | Usuário RabbitMQ |
| `SPRING_RABBITMQ_PASSWORD` | `instantpay` | Senha RabbitMQ |
| `SPRING_RABBITMQ_VIRTUAL_HOST` | `instantpay` | Virtual host |
| `SPRING_MAIL_HOST` | `mailhog` | Host SMTP (MailHog) |
| `SPRING_MAIL_PORT` | `1025` | Porta SMTP |
| `APP_ANTIFRAUD_BASE_URL` | `http://wiremock:8080` | Base URL do WireMock |
| `APP_ANTIFRAUD_TIMEOUT_MS` | `2000` | Timeout HTTP para antifraude |
| `APP_JWT_PRIVATE_KEY_PATH` | `/app/keys/private.pem` | Caminho chave privada RSA |
| `APP_JWT_PUBLIC_KEY_PATH` | `/app/keys/public.pem` | Caminho chave pública RSA |

### Perfis Spring

#### `local` (Desenvolvimento Local)
```yaml
# application-local.yml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/instantpay
    hikari:
      maximum-pool-size: 10
  jpa:
    show-sql: true
  data:
    redis:
      host: localhost
  rabbitmq:
    host: localhost
  mail:
    host: localhost
app:
  antifraud:
    base-url: http://localhost:8089
  jwt:
    private-key-path: keys/private.pem
    public-key-path: keys/public.pem
```

#### `docker` (Produção/Docker Compose)
```yaml
# application-docker.yml (ativado automaticamente no docker-compose)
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

#### `test` (Testes Automatizados)
```yaml
# application-test.yml (Testcontainers)
spring:
  datasource:
    url: jdbc:tc:postgresql:16:///instantpay  # Testcontainers JDBC URL
  data:
    redis:
      host: localhost
  rabbitmq:
    host: localhost
    virtual-host: /
    username: guest
    password: guest
app:
  antifraud:
    base-url: http://localhost:8089
    timeout-ms: 1000
  idempotency:
    ttl-hours: 1  # TTL menor para testes
```

---

## 🔐 Geração de Chaves RSA (JWT)

### Automática (Docker / Profile Local)

O projeto inclui **duas mecanismos automáticos**:

1. **`docker-entrypoint.sh`** - Executado no container antes do app:
   ```bash
   # Verifica se /app/keys/private.pem e public.pem existem
   # Se não, gera com openssl genrsa 2048
   ```

2. **`AutoKeyGenerator`** (Spring Bean, profiles `local`/`docker`):
   ```java
   @PostConstruct
   public void generateKeysIfMissing() {
       // Gera chaves via KeyPairGenerator se arquivos não existirem
       // Salva em formato PKCS#8 (private) e X.509 (public)
   }
   ```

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
| **App HTTP** | 8080 | HTTP/1.1 | REST API |
| **App Actuator** | 9090 | HTTP/1.1 | Health, Metrics, Prometheus |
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
# Verificar se chaves existem no container
docker-compose exec app ls -la /app/keys/

# Se não existirem, o entrypoint deveria ter gerado
# Forçar regeneração:
docker-compose exec app rm /app/keys/*.pem
docker-compose restart app
```

### RabbitMQ - "Connection refused" ou "ACCESS_REFUSED"
```bash
# Verificar credenciais no docker-compose.yml
# Usuário: instantpay / Senha: instantpay / Vhost: instantpay

# Ver logs
docker-compose logs rabbitmq

# Acessar management UI para diagnosticar
# http://localhost:15672 (instantpay/instantpay)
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
- [ ] RabbitMQ Management: http://localhost:15672 (login: instantpay/instantpay)
- [ ] WireMock Admin: http://localhost:8089/__admin
- [ ] POST `/api/v1/users` cria usuário COMMON e MERCHANT
- [ ] POST `/api/v1/auth/login` retorna JWT
- [ ] POST `/api/v1/wallets/deposit` com JWT funciona
- [ ] POST `/api/v1/transfers` com JWT + Idempotency-Key funciona
- [ ] Transferência > R$ 10.000 retorna 422 (antifraud rejected)
- [ ] E-mail aparece no MailHog após transferência