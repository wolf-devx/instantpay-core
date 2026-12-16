package com.instantpay.core.infrastructure.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.out.IdempotencyPort;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Implementação do IdempotencyPort usando Redis.
 *
 * <p>Armazena respostas de transferência com TTL configurável (24h por padrão).
 * Chave formatada: "{prefixo}:{idempotencyKey}".
 *
 * <p>O payload é serializado como JSON puro (sem informação de tipo) e
 * desserializado explicitamente para {@link TransferResponse}. Isso evita o
 * problema do {@code GenericJackson2JsonRedisSerializer} sem default typing,
 * onde a leitura devolveria um {@code LinkedHashMap} em vez do DTO tipado.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService implements IdempotencyPort {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.idempotency.key-prefix:idem:}")
    private String keyPrefix;

    @Value("${app.idempotency.ttl-hours:24}")
    private long ttlHours;

    @Override
    public TransferResponse checkAndStore(String key) {
        String redisKey = keyPrefix + key;
        String cached = redisTemplate.opsForValue().get(redisKey);

        if (cached == null) {
            log.debug("Idempotency key not found in cache: {}", key);
            return null;
        }

        try {
            TransferResponse response = objectMapper.readValue(cached, TransferResponse.class);
            log.debug("Idempotency key found in cache: {}", key);
            return response;
        } catch (JsonProcessingException e) {
            // Cache corrompido ou formato incompatível: descarta e reprocessa.
            log.warn("Discarding invalid cached idempotency response for key: {}", key, e);
            redisTemplate.delete(redisKey);
            return null;
        }
    }

    @Override
    public void storeResponse(String key, TransferResponse response) {
        String redisKey = keyPrefix + key;
        try {
            String payload = objectMapper.writeValueAsString(response);
            redisTemplate.opsForValue().set(redisKey, payload, Duration.ofHours(ttlHours));
            log.debug("Stored idempotency response for key: {} (TTL: {}h)", key, ttlHours);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize idempotency response for key: {}", key, e);
            throw new IllegalStateException("Falha ao serializar resposta de idempotência", e);
        }
    }

    @Override
    public void remove(String key) {
        String redisKey = keyPrefix + key;
        redisTemplate.delete(redisKey);
        log.debug("Removed idempotency key: {}", key);
    }
}
