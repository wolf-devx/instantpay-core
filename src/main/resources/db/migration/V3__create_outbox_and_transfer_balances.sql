-- ==========================================
-- InstantPay Core - Migration V3
-- Outbox transacional e saldos pós-transferência
-- ==========================================

-- ==========================================
-- Colunas em transfers: saldos após a transferência
-- ==========================================
-- Persistir os saldos resultantes permite reconstruir exatamente a mesma
-- resposta de uma transferência quando o cache de idempotência expirou
-- (fallback ao banco), sem depender do saldo atual da carteira.
ALTER TABLE transfers
    ADD COLUMN IF NOT EXISTS payer_balance_after NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS payee_balance_after NUMERIC(19, 2);

COMMENT ON COLUMN transfers.payer_balance_after IS 'Saldo do pagador após a transferência (replay de idempotência)';
COMMENT ON COLUMN transfers.payee_balance_after IS 'Saldo do recebedor após a transferência (replay de idempotência)';

-- ==========================================
-- Tabela: outbox_events
-- ==========================================
-- Outbox transacional: o evento é gravado na MESMA transação da mudança de
-- negócio e publicado no broker depois do commit, por um poller. Isso
-- elimina a janela de perda entre "commit do banco" e "publicação no broker".
CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type      VARCHAR(200) NOT NULL,
    exchange_name   VARCHAR(100) NOT NULL,
    routing_key     VARCHAR(100) NOT NULL,
    payload         TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED')),
    attempts        INTEGER NOT NULL DEFAULT 0,
    last_error      VARCHAR(500),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at    TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_outbox_events_pending ON outbox_events(status, next_attempt_at);
CREATE INDEX idx_outbox_events_created_at ON outbox_events(created_at);

COMMENT ON TABLE outbox_events IS 'Outbox transacional: eventos de domínio aguardando publicação no broker';
COMMENT ON COLUMN outbox_events.payload IS 'Evento serializado em JSON';
COMMENT ON COLUMN outbox_events.status IS 'PENDING/PROCESSING = aguardando publicação; PUBLISHED = entregue ao broker; FAILED = esgotou tentativas';
COMMENT ON COLUMN outbox_events.next_attempt_at IS 'Controle de backoff e visibilidade (recuperação de eventos presos em PROCESSING)';
