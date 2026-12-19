-- ==========================================
-- InstantPay Core - Migration V4
-- Papel administrativo, código estruturado de falha,
-- idempotência com escopo por pagador e ledger de partidas dobradas
-- ==========================================

-- ==========================================
-- 1. Papel administrativo (separado do tipo de cliente)
-- ==========================================
-- O tipo do cliente (COMMON/MERCHANT) é uma característica de negócio.
-- O papel administrativo é uma preocupação de operação e precisa ser um
-- atributo independente: sem ele, nenhum endpoint administrativo
-- (ex.: /api/actuator/prometheus) seria acessível a qualquer usuário.
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS role VARCHAR(20) NOT NULL DEFAULT 'USER';

ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_role;
ALTER TABLE users
    ADD CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'));

COMMENT ON COLUMN users.role IS 'Papel administrativo do usuário (USER|ADMIN)';

-- ==========================================
-- 2. Código estruturado de falha
-- ==========================================
-- O replay de idempotência reconstrói o desfecho a partir de um código
-- estável, em vez de fazer parsing do texto livre de failure_reason.
ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS failure_code VARCHAR(50);

COMMENT ON COLUMN transfers.failure_code IS
    'Código estruturado da falha (ANTIFRAUD_REJECTED|ANTIFRAUD_TIMEOUT|ANTIFRAUD_UNAVAILABLE)';

-- ==========================================
-- 3. Idempotência com escopo por pagador
-- ==========================================
-- A chave de idempotência pertence ao par (pagador, chave). A restrição
-- global anterior permitia que uma chave usada por um cliente fosse
-- reutilizada por outro, expondo o desfecho de uma operação alheia.
ALTER TABLE transfers DROP CONSTRAINT IF EXISTS uk_transfers_idempotency_key;

ALTER TABLE transfers
    ADD CONSTRAINT uk_transfers_payer_idempotency UNIQUE (payer_wallet_id, idempotency_key);

COMMENT ON COLUMN transfers.idempotency_key IS
    'Chave de idempotência (UUID) do pagador para a operação; escopo por payer_wallet_id';

-- ==========================================
-- 4. Ledger de partidas dobradas
-- ==========================================
-- Fonte de verdade auditável das mutações de saldo. Append-only: cada
-- transferência gera um débito (pagador) e um crédito (recebedor); cada
-- depósito gera um crédito. Os lançamentos são gravados na mesma transação
-- que altera o saldo da carteira.
CREATE TABLE IF NOT EXISTS ledger_entries (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    wallet_id       UUID NOT NULL,
    origin_type     VARCHAR(30) NOT NULL CHECK (origin_type IN ('DEPOSIT', 'TRANSFER')),
    origin_id       UUID NOT NULL,
    entry_type      VARCHAR(20) NOT NULL CHECK (entry_type IN ('CREDIT', 'DEBIT')),
    amount          NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    balance_after   NUMERIC(19, 2) NOT NULL CHECK (balance_after >= 0),
    description     VARCHAR(500),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_ledger_entries_wallet FOREIGN KEY (wallet_id) REFERENCES wallets(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_ledger_entries_wallet_created
    ON ledger_entries(wallet_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ledger_entries_origin
    ON ledger_entries(origin_type, origin_id);

COMMENT ON TABLE ledger_entries IS
    'Ledger de partidas dobradas (append-only): SUM(CREDIT) - SUM(DEBIT) deve igualar wallets.balance';

COMMENT ON COLUMN ledger_entries.balance_after IS
    'Saldo da carteira imediatamente após o lançamento (facilita auditoria e extrato)';
