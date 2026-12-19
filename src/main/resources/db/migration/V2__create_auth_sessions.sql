-- ==========================================
-- InstantPay Core - Migration V2
-- Sessões de autenticação e refresh tokens
-- ==========================================

-- ==========================================
-- Tabela: auth_sessions
-- ==========================================
CREATE TABLE auth_sessions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL,
    device_fingerprint  VARCHAR(255),
    ip_address          VARCHAR(45),
    user_agent          VARCHAR(500),
    active              BOOLEAN NOT NULL DEFAULT true,
    revoked_at          TIMESTAMP WITH TIME ZONE,
    revoked_reason      VARCHAR(255),
    last_used_at        TIMESTAMP WITH TIME ZONE,
    expires_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX idx_auth_sessions_user_id ON auth_sessions(user_id);
CREATE INDEX idx_auth_sessions_revoked ON auth_sessions(revoked_at);
CREATE INDEX idx_auth_sessions_expires ON auth_sessions(expires_at);

COMMENT ON TABLE auth_sessions IS 'Sessões de autenticação ativas por usuário/dispositivo';
COMMENT ON COLUMN auth_sessions.device_fingerprint IS 'Impressão digital do dispositivo (opcional)';
COMMENT ON COLUMN auth_sessions.revoked_reason IS 'Motivo do revogamento da sessão';

-- ==========================================
-- Tabela: refresh_tokens
-- ==========================================
CREATE TABLE refresh_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id      UUID NOT NULL,
    token_hash      VARCHAR(64) NOT NULL,
    expires_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at         TIMESTAMP WITH TIME ZONE,
    revoked_at      TIMESTAMP WITH TIME ZONE,
    revoked_reason  VARCHAR(255),
    replaced_by     UUID,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_refresh_tokens_session FOREIGN KEY (session_id) REFERENCES auth_sessions(id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_tokens_replaced_by FOREIGN KEY (replaced_by) REFERENCES refresh_tokens(id) ON DELETE SET NULL,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash)
);

CREATE INDEX idx_refresh_tokens_hash ON refresh_tokens(token_hash);
CREATE INDEX idx_refresh_tokens_session ON refresh_tokens(session_id);
CREATE INDEX idx_refresh_tokens_used ON refresh_tokens(used_at);
CREATE INDEX idx_refresh_tokens_expires ON refresh_tokens(expires_at);

COMMENT ON TABLE refresh_tokens IS 'Refresh tokens rotacionados (hash SHA-256) por sessão';
COMMENT ON COLUMN refresh_tokens.token_hash IS 'Hash SHA-256 do token (o token em claro nunca é persistido)';
COMMENT ON COLUMN refresh_tokens.replaced_by IS 'Token que substituiu este durante a rotação';
COMMENT ON COLUMN refresh_tokens.used_at IS 'Instante em que o token foi consumido (uso único)';

-- Trigger de atualização automática de updated_at
CREATE TRIGGER update_auth_sessions_updated_at BEFORE UPDATE ON auth_sessions
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();
