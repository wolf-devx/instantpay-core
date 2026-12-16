# Referência da API - InstantPay Core

> Documentação completa de todos os endpoints, headers, payloads e códigos de erro.

---

## 📋 Visão Geral

| Item | Detalhe |
|---|---|
| **Base URL** | `http://localhost:8080/api` |
| **Versão** | v1 |
| **Formato** | JSON (request/response) |
| **Autenticação** | JWT Bearer Token (RS256) |
| **Idempotência** | Header `Idempotency-Key` (UUID v4) obrigatório em POST `/transfers` |
| **Correlation ID** | Header `X-Correlation-ID` (opcional, gerado automaticamente) |

---

## 🔐 Autenticação

### Obter Access Token

```http
POST /api/v1/auth/login
Content-Type: application/json

{
  "document": "12345678901",
  "password": "Senha@123"
}
```

**Response (200 OK):**
```json
{
  "accessToken": "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9...",
  "refreshToken": "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "issuedAt": "2024-01-15T10:30:00Z"
}
```

### Usar Token

```http
Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9...
```

### Refresh Token (Não Implementado - Placeholder)

```http
POST /api/v1/auth/refresh
Authorization: Bearer <refresh_token>
```

---

## 👥 Endpoints de Usuário

### Criar Usuário (Público)

```http
POST /api/v1/users
Content-Type: application/json
```

**Request - Pessoa Física (COMMON):**
```json
{
  "document": "12345678901",
  "email": "joao@email.com",
  "fullName": "João Silva",
  "password": "Senha@123"
}
```

**Request - Pessoa Jurídica (MERCHANT):**
```json
{
  "document": "12345678000195",
  "email": "loja@email.com",
  "fullName": "Loja do João",
  "password": "Senha@123"
}
```

**Regras de Validação:**
| Campo | Regras |
|---|---|
| `document` | CPF (11 dígitos) ou CNPJ (14 dígitos), apenas números, único |
| `email` | Formato válido, único, max 255 chars |
| `fullName` | 2-255 caracteres |
| `password` | 8-100 chars, maiúscula, minúscula, número, caractere especial |

**Response (201 Created):**
```json
{
  "id": "uuid",
  "document": "12345678901",
  "email": "joao@email.com",
  "fullName": "João Silva",
  "type": "COMMON",
  "active": true,
  "wallet": {
    "id": "uuid",
    "balance": 0.00
  },
  "createdAt": "2024-01-15T10:30:00Z"
}
```

---

## 💳 Endpoints de Carteira

### Depósito (Requer Autenticação)

```http
POST /api/v1/wallets/deposit
Authorization: Bearer <access_token>
Content-Type: application/json
```

**Request:**
```json
{
  "amount": 500.00,
  "description": "Depósito inicial via PIX"
}
```

**Regras:**
- `amount` ≥ 0.01
- `description` opcional, max 500 chars

**Response (200 OK):**
```json
{
  "walletId": "uuid",
  "balance": 500.00,
  "previousBalance": 0.00
}
```

### Consultar Saldo (Requer Autenticação)

```http
GET /api/v1/wallets/me
Authorization: Bearer <access_token>
```

**Response (200 OK):**
```json
{
  "walletId": "uuid",
  "balance": 500.00,
  "version": 3
}
```

> Em consultas o campo `previousBalance` não se aplica e é omitido da resposta.

---

## ⚡ Endpoints de Transferência

### Transferência Instantânea (Requer Autenticação + Idempotência)

```http
POST /api/v1/transfers
Authorization: Bearer <access_token>
Idempotency-Key: <uuid-v4>
Content-Type: application/json
```

**Request:**
```json
{
  "payeeDocument": "12345678000195",
  "amount": 100.00,
  "description": "Pagamento compra #123"
}
```

**Regras de Negócio:**
| Regra | Descrição |
|---|---|
| **Idempotência** | Header `Idempotency-Key` (UUID) obrigatório. TTL 24h no Redis. |
| **Perfil** | Usuário MERCHANT **não pode enviar**, apenas receber. |
| **Saldo** | Pagador deve ter saldo ≥ valor. |
| **Auto-transferência** | Bloqueado (payer ≠ payee). |
| **Antifraude** | Consulta WireMock: ≤ R$ 10.000 = APROVADO, > R$ 10.000 = NEGADO. |
| **Atomicidade** | Débito + Crédito em única transação `@Transactional`. |
| **Locks** | `PESSIMISTIC_WRITE` ordenado por `walletId` (deadlock prevention). |

**Response - Sucesso (200 OK):**
```json
{
  "transferId": "uuid",
  "payerWalletId": "uuid",
  "payeeWalletId": "uuid",
  "amount": 100.00,
  "description": "Pagamento compra #123",
  "status": "COMPLETED",
  "antifraudTransactionId": "uuid",
  "antifraudReason": "APPROVED",
  "antifraudRiskScore": 15,
  "payerNewBalance": 400.00,
  "payeeNewBalance": 100.00,
  "createdAt": "2024-01-15T10:30:00Z",
  "completedAt": "2024-01-15T10:30:01Z"
}
```

**Response - Idempotência (200 OK - Cached):**
```json
{
  "transferId": "uuid",
  "payerWalletId": "uuid",
  "payeeWalletId": "uuid",
  "amount": 100.00,
  "description": "Pagamento compra #123",
  "status": "COMPLETED",
  "antifraudTransactionId": "uuid",
  "antifraudReason": "APPROVED",
  "antifraudRiskScore": 15,
  "payerNewBalance": 400.00,
  "payeeNewBalance": 100.00,
  "createdAt": "2024-01-15T10:30:00Z",
  "completedAt": "2024-01-15T10:30:01Z"
}
```
> Mesma resposta da primeira requisição, sem reprocessar.

### Consultar Transferência (Requer Autenticação)

```http
GET /api/v1/transfers/{transferId}
Authorization: Bearer <access_token>
```

**Response (200 OK):**
```json
{
  "transferId": "uuid",
  "payerWalletId": "uuid",
  "payeeWalletId": "uuid",
  "amount": 100.00,
  "description": "Pagamento compra #123",
  "status": "COMPLETED",
  "antifraudTransactionId": "uuid",
  "antifraudReason": "APPROVED",
  "antifraudRiskScore": 15,
  "payerNewBalance": 400.00,
  "payeeNewBalance": 100.00,
  "createdAt": "2024-01-15T10:30:00Z",
  "completedAt": "2024-01-15T10:30:01Z"
}
```

### Listar Transferências (Requer Autenticação)

```http
GET /api/v1/transfers?page=0&size=20
Authorization: Bearer <access_token>
```

**Response (200 OK):**
```json
{
  "content": [
    {
      "transferId": "uuid",
      "payerWalletId": "uuid",
      "payeeWalletId": "uuid",
      "amount": 100.00,
      "description": "Pagamento compra #123",
      "status": "COMPLETED",
      "antifraudTransactionId": "uuid",
      "antifraudReason": "APPROVED",
      "antifraudRiskScore": 15,
      "payerNewBalance": 400.00,
      "payeeNewBalance": 100.00,
      "createdAt": "2024-01-15T10:30:00Z",
      "completedAt": "2024-01-15T10:30:01Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1
}
```

---

## ❌ Códigos de Erro (RFC 7807)

Todos os erros seguem o padrão **Problem Details for HTTP APIs (RFC 7807)**.

### Formato Padrão

```json
{
  "type": "https://instantpay.core/errors/<error-code>",
  "title": "Human Readable Title",
  "status": 4xx,
  "detail": "Descrição detalhada do erro",
  "instance": "/api/v1/transfers",
  "trace_id": "uuid-correlation-id",
  "timestamp": "2024-01-15T10:30:00Z"
}
```

### Tabela de Erros

| HTTP Status | Type (URI) | Title | Quando Ocorre |
|---|---|---|---|
| **400** | `validation-error` | Validation Error | Campo inválido (Bean Validation) |
| **400** | `malformed-request` | Malformed Request | JSON inválido |
| **400** | `type-mismatch` | Type Mismatch | Parâmetro com tipo errado |
| **400** | `missing-header` | Missing Header | Header obrigatório ausente |
| **400** | `self-transfer-not-allowed` | Self Transfer Not Allowed | Tentativa de transferir para si mesmo |
| **401** | `unauthorized` | Unauthorized | Token JWT ausente, inválido ou expirado |
| **401** | `bad-credentials` | Bad Credentials | Documento/senha incorretos no login |
| **403** | `user-inactive` | User Inactive | Usuário desativado |
| **403** | `merchant-cannot-send` | Merchant Cannot Send | Usuário MERCHANT tentou enviar transferência |
| **403** | `access-denied` | Access Denied | Acesso negado (ex: actuator admin) |
| **404** | `wallet-not-found` | Wallet Not Found | Carteira não encontrada |
| **404** | `payee-not-found` | Payee Not Found | Recebedor não encontrado |
| **409** | `user-already-exists` | User Already Exists | CPF/CNPJ ou e-mail já cadastrado |
| **409** | `data-integrity-violation` | Data Integrity Violation | Violação de constraint única |
| **422** | `insufficient-balance` | Insufficient Balance | Saldo < valor da transferência |
| **422** | `antifraud-rejected` | Antifraud Rejected | Antifraude negou (valor > R$ 10.000) |
| **422** | `invalid-amount` | Invalid Amount | Valor ≤ 0 ou fora dos limites |
| **422** | `invalid-document` | Invalid Document | CPF/CNPJ formato inválido |
| **502** | `antifraud-unavailable` | Antifraud Unavailable | Serviço antifraude indisponível (Circuit Breaker OPEN) |
| **504** | `antifraud-timeout` | Antifraud Timeout | Timeout na chamada ao antifraude (> 2s) |
| **500** | `internal-error` | Internal Server Error | Erro inesperado não tratado |

---

### Exemplos de Erro

#### 422 - Saldo Insuficiente
```json
{
  "type": "https://instantpay.core/errors/insufficient-balance",
  "title": "Insufficient Balance",
  "status": 422,
  "detail": "Saldo insuficiente. Saldo atual: 50.00, Valor solicitado: 100.00",
  "instance": "/api/v1/transfers",
  "trace_id": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "timestamp": "2024-01-15T10:30:00Z"
}
```

#### 422 - Antifraude Negado (> R$ 10.000)
```json
{
  "type": "https://instantpay.core/errors/antifraud-rejected",
  "title": "Antifraud Rejected",
  "status": 422,
  "detail": "Transferência negada pelo antifraude. Motivo: HIGH_RISK_AMOUNT_EXCEEDS_LIMIT, Risk Score: 95",
  "instance": "/api/v1/transfers",
  "trace_id": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "timestamp": "2024-01-15T10:30:00Z",
  "errors": {
    "antifraudTransactionId": "uuid",
    "reason": "HIGH_RISK_AMOUNT_EXCEEDS_LIMIT",
    "riskScore": 95
  }
}
```

#### 403 - MERCHANT Não Pode Enviar
```json
{
  "type": "https://instantpay.core/errors/merchant-cannot-send",
  "title": "Merchant Cannot Send",
  "status": 403,
  "detail": "Lojistas (MERCHANT) não podem enviar transferências, apenas receber",
  "instance": "/api/v1/transfers",
  "trace_id": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "timestamp": "2024-01-15T10:30:00Z"
}
```

#### 400 - Validação
```json
{
  "type": "https://instantpay.core/errors/validation-error",
  "title": "Validation Error",
  "status": 400,
  "detail": "Um ou mais campos de validação falharam",
  "instance": "/api/v1/users",
  "trace_id": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "timestamp": "2024-01-15T10:30:00Z",
  "errors": {
    "document": "Documento deve ser CPF (11 dígitos) ou CNPJ (14 dígitos) apenas números",
    "password": "Senha deve conter: maiúscula, minúscula, número e caractere especial"
  }
}
```

---

## 📊 Status de Transferência

| Status | Descrição | Próximo |
|---|---|---|
| `PENDING` | Criada, aguardando antifraude | `AUTHORIZED` ou `FAILED` |
| `AUTHORIZED` | Aprovada pelo antifraude | `COMPLETED` ou `FAILED` |
| `COMPLETED` | Débito + Crédito efetivados | **Final** |
| `FAILED` | Negada ou erro técnico | **Final** |

---

## 🎯 Limites Configuráveis

| Limite | Padrão | Configuração |
|---|---|---|
| Valor mínimo transferência | R$ 0,01 | `app.transfer.min-amount` |
| Valor máximo transferência | R$ 100.000,00 | `app.transfer.max-amount` |
| MERCHANT pode enviar | `false` | `app.transfer.merchant-can-send` |
| TTL Idempotência | 24 horas | `app.idempotency.ttl-hours` |
| Timeout Antifraude | 2000ms | `app.antifraud.timeout-ms` |
| Expiração Access Token | 60 min | `app.jwt.access-token-expiration-minutes` |
| Expiração Refresh Token | 30 dias | `app.jwt.refresh-token-expiration-days` |

---

## 🧪 Exemplos Completos (cURL)

### Fluxo Completo

```bash
#!/bin/bash
# fluxo-completo.sh

BASE="http://localhost:8080/api"

# 1. Criar usuário COMMON
echo "=== Criando usuário COMMON ==="
curl -s -X POST "$BASE/v1/users" \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678901","email":"joao@test.com","fullName":"João Silva","password":"Senha@123"}' | jq

# 2. Criar usuário MERCHANT
echo -e "\n=== Criando usuário MERCHANT ==="
curl -s -X POST "$BASE/v1/users" \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678000195","email":"loja@test.com","fullName":"Loja do João","password":"Senha@123"}' | jq

# 3. Login COMMON
echo -e "\n=== Login COMMON ==="
TOKEN=$(curl -s -X POST "$BASE/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"document":"12345678901","password":"Senha@123"}' | jq -r .accessToken)
echo "Token: $TOKEN"

# 4. Depósito R$ 5.000
echo -e "\n=== Depósito R$ 5.000 ==="
curl -s -X POST "$BASE/v1/wallets/deposit" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"amount":5000.00,"description":"Depósito inicial"}' | jq

# 5. Transferência APROVADA (R$ 1.000)
echo -e "\n=== Transferência APROVADA (R$ 1.000) ==="
curl -s -X POST "$BASE/v1/transfers" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":1000.00,"description":"Compra aprovada"}' | jq

# 6. Transferência NEGADA (R$ 15.000)
echo -e "\n=== Transferência NEGADA (R$ 15.000) ==="
curl -s -X POST "$BASE/v1/transfers" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":15000.00,"description":"Valor alto negado"}' | jq

# 7. Idempotência (mesma chave)
echo -e "\n=== Testando Idempotência ==="
KEY=$(uuidgen)
curl -s -X POST "$BASE/v1/transfers" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $KEY" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":100.00,"description":"Teste idempotência"}' | jq
echo "--- Segunda requisição mesma chave ---"
curl -s -X POST "$BASE/v1/transfers" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $KEY" \
  -H "Content-Type: application/json" \
  -d '{"payeeDocument":"12345678000195","amount":100.00,"description":"Teste idempotência"}' | jq
```

---

## 🔗 Links Úteis

- **Swagger UI:** http://localhost:8080/api/swagger-ui.html
- **OpenAPI Spec:** http://localhost:8080/api/v3/api-docs
- **Actuator Health:** http://localhost:8080/api/actuator/health
- **Prometheus Metrics:** http://localhost:8080/api/actuator/prometheus