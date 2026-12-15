-- ==========================================
-- InstantPay Core - Migration V1
-- Criação do schema inicial
-- ==========================================

-- Extensões necessárias
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ==========================================
-- Tabela: users
-- ==========================================
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document        VARCHAR(14) NOT NULL,
    email           VARCHAR(255) NOT NULL,
    full_name       VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    type            VARCHAR(20) NOT NULL CHECK (type IN ('COMMON', 'MERCHANT')),
    active          BOOLEAN NOT NULL DEFAULT true,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_users_document UNIQUE (document),
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE INDEX idx_users_document ON users(document);
CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_users_type ON users(type);
CREATE INDEX idx_users_active ON users(active);

COMMENT ON TABLE users IS 'Usuários do sistema (Pessoa Física - COMMON, Pessoa Jurídica - MERCHANT)';
COMMENT ON COLUMN users.document IS 'CPF (11 dígitos) ou CNPJ (14 dígitos) - apenas números';
COMMENT ON COLUMN users.type IS 'COMMON = Pessoa Física, MERCHANT = Lojista/Pessoa Jurídica';

-- ==========================================
-- Tabela: wallets
-- ==========================================
CREATE TABLE wallets (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL,
    balance         NUMERIC(19,2) NOT NULL DEFAULT 0.00 CHECK (balance >= 0),
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uk_wallets_user_id UNIQUE (user_id)
);

CREATE INDEX idx_wallets_user_id ON wallets(user_id);

COMMENT ON TABLE wallets IS 'Carteiras digitais dos usuários';
COMMENT ON COLUMN wallets.balance IS 'Saldo atual em centavos (2 casas decimais)';
COMMENT ON COLUMN wallets.version IS 'Versionamento otimista para controle de concorrência';

-- ==========================================
-- Tabela: transfers
-- ==========================================
CREATE TABLE transfers (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payer_wallet_id             UUID NOT NULL,
    payee_wallet_id             UUID NOT NULL,
    amount                      NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    description                 VARCHAR(500),
    idempotency_key             VARCHAR(36) NOT NULL,
    status                      VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                                    CHECK (status IN ('PENDING', 'AUTHORIZED', 'COMPLETED', 'FAILED')),
    antifraud_transaction_id    VARCHAR(36),
    antifraud_reason            VARCHAR(100),
    antifraud_risk_score        INTEGER,
    failure_reason              VARCHAR(500),
    created_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at                TIMESTAMP WITH TIME ZONE,

    CONSTRAINT fk_transfers_payer_wallet FOREIGN KEY (payer_wallet_id) REFERENCES wallets(id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfers_payee_wallet FOREIGN KEY (payee_wallet_id) REFERENCES wallets(id) ON DELETE RESTRICT,
    CONSTRAINT uk_transfers_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT chk_transfers_different_wallets CHECK (payer_wallet_id != payee_wallet_id)
);

CREATE INDEX idx_transfers_payer_wallet ON transfers(payer_wallet_id);
CREATE INDEX idx_transfers_payee_wallet ON transfers(payee_wallet_id);
CREATE INDEX idx_transfers_status ON transfers(status);
CREATE INDEX idx_transfers_idempotency_key ON transfers(idempotency_key);
CREATE INDEX idx_transfers_created_at ON transfers(created_at);

COMMENT ON TABLE transfers IS 'Transferências instantâneas entre carteiras';
COMMENT ON COLUMN transfers.idempotency_key IS 'Chave de idempotência (UUID) para garantir processamento único';
COMMENT ON COLUMN transfers.status IS 'PENDING -> AUTHORIZED -> COMPLETED | FAILED';
COMMENT ON COLUMN transfers.antifraud_risk_score IS 'Score de risco retornado pelo antifraude (0-100)';

-- ==========================================
-- Trigger para atualização automática de updated_at
-- ==========================================
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ language 'plpgsql';

CREATE TRIGGER update_users_updated_at BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

CREATE TRIGGER update_wallets_updated_at BEFORE UPDATE ON wallets
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

-- ==========================================
-- Função auxiliar para validação de CPF/CNPJ
-- ==========================================
CREATE OR REPLACE FUNCTION validate_cpf_cnpj(doc VARCHAR)
RETURNS BOOLEAN AS $$
DECLARE
    clean_doc VARCHAR;
    len INTEGER;
BEGIN
    clean_doc := regexp_replace(doc, '\D', '', 'g');
    len := length(clean_doc);

    IF len = 11 THEN
        -- Validação básica de CPF
        RETURN clean_doc ~ '^\d{11}$' AND clean_doc NOT IN (
            '00000000000','11111111111','22222222222','33333333333',
            '44444444444','55555555555','66666666666','77777777777',
            '88888888888','99999999999'
        );
    ELSIF len = 14 THEN
        -- Validação básica de CNPJ
        RETURN clean_doc ~ '^\d{14}$' AND clean_doc NOT IN (
            '00000000000000','11111111111111','22222222222222','33333333333333',
            '44444444444444','55555555555555','66666666666666','77777777777777',
            '88888888888888','99999999999999'
        );
    END IF;
    RETURN FALSE;
END;
$$ LANGUAGE plpgsql IMMUTABLE;

-- Constraint de validação de documento
ALTER TABLE users ADD CONSTRAINT chk_users_valid_document CHECK (validate_cpf_cnpj(document));