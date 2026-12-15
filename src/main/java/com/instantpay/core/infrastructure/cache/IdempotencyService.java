package com.instantpay.core.infrastructure.cache;

import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.out.IdempotencyPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/**
 * Implementação do IdempotencyPort usando Redis.
 *
 * <p>Armazena respostas de transferência com TTL de 24h.
 * Chave formatada: "idem:{idempotencyKey}"
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService implements IdempotencyPort {

    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${app.idempotency.key-prefix:idem:}")
    private String keyPrefix;

    @Value("${app.idempotency.ttl-hours:24}")
    private long ttlHours;

    @Override
    public TransferResponse checkAndStore(String key) {
        String redisKey = keyPrefix + key;
        Object cached = redisTemplate.opsForValue().get(redisKey);

        if (cached instanceof TransferResponse response) {
            log.debug("Idempotency key found in cache: {}", key);
            return response;
        }

        log.debug("Idempotency key not found in cache: {}", key);
        return null;
    }

    @Override
    public void storeResponse(String key, TransferResponse response) {
        String redisKey = keyPrefix + key;
        redisTemplate.opsForValue().set(redisKey, response, Duration.ofHours(ttlHours));
        log.debug("Stored idempotency response for key: {} (TTL: {}h)", key, ttlHours);
    }

    @Override
    public void remove(String key) {
        String redisKey = keyPrefix + key;
        redisTemplate.delete(redisKey);
        log.debug("Removed idempotency key: {}", key);
    }
}