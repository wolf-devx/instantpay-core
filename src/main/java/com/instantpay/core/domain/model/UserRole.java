package com.instantpay.core.domain.model;

/**
 * Papel administrativo do usuário.
 *
 * <p>Deliberadamente separado de {@link UserType}: o tipo do cliente (pessoa
 * física ou lojista) é uma característica de negócio, enquanto o papel
 * administrativo é uma preocupação de operação. Misturar os dois exigiria
 * estender o {@code CHECK} do banco e poluir o modelo de negócio.
 *
 * <ul>
 *   <li>{@link #USER} — usuário comum, sem acesso a endpoints administrativos.</li>
 *   <li>{@link #ADMIN} — administrador do sistema (métricas, diagnóstico,
 *       operações administrativas).</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public enum UserRole {

    /**
     * Papel padrão atribuído a todo usuário cadastrado.
     */
    USER,

    /**
     * Papel administrativo. Atribuído apenas por bootstrap explícito
     * (variável de ambiente) ou por promoção manual no banco.
     */
    ADMIN
}
