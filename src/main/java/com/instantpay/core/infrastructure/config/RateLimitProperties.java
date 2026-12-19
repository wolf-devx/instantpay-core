package com.instantpay.core.infrastructure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Propriedades de configuração do limitador de requisições.
 *
 * <p>Cada regra define um limite de requisições por janela. As chaves das
 * regras são interpretadas pelo
 * {@link com.instantpay.core.infrastructure.security.RateLimitInterceptor}:
 *
 * <ul>
 *   <li>{@code login} — autenticação (identidade: IP + documento)</li>
 *   <li>{@code registration} — criação de conta (identidade: IP)</li>
 *   <li>{@code transfer} — transferências (identidade: usuário autenticado)</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@ConfigurationProperties(prefix = "app.rate-limit")
@Getter
@Setter
public class RateLimitProperties {

    /**
     * Habilita o limitador. Desabilitado apenas em testes automatizados.
     */
    @Getter
    @Setter
    private boolean enabled = true;

    /**
     * Prefixo das chaves no Redis.
     */
    private String keyPrefix = "ratelimit:";

    /**
     * Regras por nome: {@code limite} e {@code janela em segundos}.
     *
     * <p>Os valores abaixo são padrões conservadores e podem ser sobrescritos
     * em {@code application.yml}.
     */
    private Map<String, Rule> rules = defaultRules();

    private static Map<String, Rule> defaultRules() {
        Map<String, Rule> defaults = new LinkedHashMap<>();
        defaults.put("login", new Rule(20, 60));
        defaults.put("login-document", new Rule(10, 300));
        defaults.put("registration", new Rule(10, 3600));
        defaults.put("transfer", new Rule(60, 60));
        return defaults;
    }

    /**
     * Regra de limitação.
     */
    @Getter
    @Setter
    public static class Rule {

        /**
         * Máximo de requisições permitidas na janela.
         */
        private long limit = 10;

        /**
         * Tamanho da janela, em segundos.
         */
        private long windowSeconds = 60;

        public Rule() {
        }

        public Rule(long limit, long windowSeconds) {
            this.limit = limit;
            this.windowSeconds = windowSeconds;
        }
    }
}
