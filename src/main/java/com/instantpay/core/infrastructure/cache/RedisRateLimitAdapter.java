package com.instantpay.core.infrastructure.cache;

import com.instantpay.core.application.port.out.RateLimitPort;
import com.instantpay.core.domain.exception.RateLimitExceededException;
import com.instantpay.core.infrastructure.config.RateLimitProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Implementação do {@link RateLimitPort} com janela fixa apoiada no Redis.
 *
 * <p>O contador é incrementado de forma atômica por script Lua
 * ({@code INCR} + {@code EXPIRE} na primeira ocorrência da janela), evitando
 * corrida entre instâncias concorrentes da aplicação.
 *
 * <p>Em caso de indisponibilidade do Redis, o limitador <em>falha de forma
 * aberta</em> (permite a operação e registra o aviso): a indisponibilidade do
 * cache não pode se transformar em indisponibilidade do serviço.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RedisRateLimitAdapter implements RateLimitPort {

    /**
     * Incremento atômico do contador e definição da expiração da janela.
     */
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('incr', KEYS[1]); " +
                    "if current == 1 then redis.call('expire', KEYS[1], ARGV[1]); end; " +
                    "return current;",
            Long.class
    );

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;

    @Override
    public boolean tryAcquire(String rule, String identity) {
        RateLimitProperties.Rule limit = properties.getRules().get(rule);
        if (!properties.getEnabled() || limit == null || limit.getLimit() <= 0) {
            return true;
        }

        try {
            Long current = redisTemplate.execute(INCREMENT_SCRIPT, List.of(redisKey(rule, identity)),
                    String.valueOf(limit.getWindowSeconds()));
            long count = current == null ? 1L : current;
            return count <= limit.getLimit();
        } catch (Exception e) {
            // Falha aberta: o limitador nunca pode derrubar o serviço.
            log.warn("Rate limiter indisponível (regra: {}): {}", rule, e.getMessage());
            return true;
        }
    }

    @Override
    public void enforce(String rule, String identity) {
        if (!tryAcquire(rule, identity)) {
            RateLimitProperties.Rule limit = properties.getRules().get(rule);
            long retryAfter = limit != null ? limit.getWindowSeconds() : 60L;
            log.warn("Rate limit excedido - regra: {}, identidade: {}", rule, identity);
            throw new RateLimitExceededException(rule, retryAfter);
        }
    }

    @Override
    public long retryAfterSeconds(String rule, String identity) {
        RateLimitProperties.Rule limit = properties.getRules().get(rule);
        if (limit == null) {
            return 0L;
        }
        return limit.getWindowSeconds();
    }

    private String redisKey(String rule, String identity) {
        return properties.getKeyPrefix() + rule + ":" + identity;
    }
}
