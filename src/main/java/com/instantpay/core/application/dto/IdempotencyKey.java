package com.instantpay.core.application.dto;

import java.util.Objects;
import java.util.UUID;

/**
 * Chave de idempotência com escopo de dono.
 *
 * <p>A chave de idempotência só é única no contexto de quem a originou. Por
 * isso, a chave é sempre carregada junto com o <em>dono</em> (o usuário
 * autenticado que executa a operação). Isso torna estruturalmente impossível
 * reutilizar uma chave de outro cliente: qualquer tentativa de consulta sem
 * o escopo do dono é rejeitada pela porta de saída.
 *
 * <p>Representação composta ({@link #scoped()}): {@code <ownerId>:<valor>}.
 *
 * @param ownerId usuário dono da chave (pagador autenticado)
 * @param value   valor opaco da chave, fornecido pelo cliente
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public record IdempotencyKey(UUID ownerId, String value) {

    public IdempotencyKey {
        Objects.requireNonNull(ownerId, "ownerId da chave de idempotência é obrigatório");
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Valor da chave de idempotência é obrigatório");
        }
        value = value.trim();
    }

    /**
     * Chave composta, usada como namespace no cache distribuído.
     */
    public String scoped() {
        return ownerId + ":" + value;
    }

    @Override
    public String toString() {
        return scoped();
    }
}
