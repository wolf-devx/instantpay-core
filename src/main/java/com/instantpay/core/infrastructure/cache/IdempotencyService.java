package com.instantpay.core.infrastructure.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.instantpay.core.application.dto.IdempotencyKey;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.out.IdempotencyPort;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Implementação do IdempotencyPort usando Redis.
 *
 * <p>Armazena resultados de transferência com TTL configurável (24h por padrão).
 * Chave formatada: "{prefixo}:{ownerId}:{idempotencyKey}".
 *
 * <p><strong>Isolamento por dono:</strong> o namespace da chave inclui sempre o
 * usuário dono da operação. Sem esse escopo, duas requisições de clientes
 * distintos com a mesma chave colidiriam, e uma delas receberia o desfecho
 * (resposta ou erro) de uma operação que não executou — vazamento de dados
 * entre clientes. O dono também é gravado no payload e revalidado na leitura,
 * como defesa em profundidade caso o namespace seja alterado por configuração.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService implements IdempotencyPort {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private static final String STATE_PROCESSING = "PROCESSING";
    private static final String STATE_COMPLETED = "COMPLETED";
    private static final String STATE_FAILED = "FAILED";
    private static final String FIELD_OWNER = "ownerId";

    /**
     * Remove a chave somente se ela ainda pertence à reserva informada (token).
     */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('get', KEYS[1]); " +
                    "if not v then return 0 end; " +
                    "local ok, obj = pcall(cjson.decode, v); " +
                    "if ok and obj and obj['state'] == 'PROCESSING' and obj['token'] == ARGV[1] then " +
                    "return redis.call('del', KEYS[1]) else return 0 end",
            Long.class
    );

    /**
     * Substitui o valor PROCESSING da própria reserva pelo desfecho final.
     */
    private static final DefaultRedisScript<Long> STORE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('get', KEYS[1]); " +
                    "if not v then return 0 end; " +
                    "local ok, obj = pcall(cjson.decode, v); " +
                    "if ok and obj and obj['state'] == 'PROCESSING' and obj['token'] == ARGV[1] then " +
                    "redis.call('set', KEYS[1], ARGV[2], 'PX', ARGV[3]); return 1 else return 0 end",
            Long.class
    );

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.idempotency.key-prefix:idem:}")
    private String keyPrefix;

    @Value("${app.idempotency.ttl-hours:24}")
    private long ttlHours;

    /**
     * TTL da reserva em estado PROCESSING. Menor que o TTL final para que uma
     * requisição que morreu sem commit não bloqueie a chave por 24h.
     */
    @Value("${app.idempotency.processing-ttl-minutes:5}")
    private long processingTtlMinutes;

    @Override
    public ReservationResult tryReserve(IdempotencyKey key) {
        String redisKey = redisKey(key);

        for (int attempt = 0; attempt < 2; attempt++) {
            String token = UUID.randomUUID().toString();

            Boolean acquired = redisTemplate.opsForValue()
                    .setIfAbsent(redisKey, processingPayload(key, token), processingTtl());

            if (Boolean.TRUE.equals(acquired)) {
                log.debug("Idempotency key reserved for owner: {}", key.ownerId());
                return new Acquired(token);
            }

            String cached = redisTemplate.opsForValue().get(redisKey);
            if (cached == null) {
                // Chave expirou/foi removida entre o SET NX e o GET: tenta novamente.
                continue;
            }

            try {
                ReservationResult parsed = parseCachedValue(cached, key);
                if (parsed != null) {
                    log.debug("Idempotency key already present for owner: {}", key.ownerId());
                    return parsed;
                }
                // Valor com estado desconhecido: trata como cache corrompido.
                log.warn("Discarding idempotency value with unknown state for owner: {}", key.ownerId());
                redisTemplate.delete(redisKey);
            } catch (Exception e) {
                // Cache corrompido: descarta e tenta reservar novamente.
                log.warn("Discarding invalid cached idempotency value for owner: {}", key.ownerId(), e);
                redisTemplate.delete(redisKey);
            }
        }

        // Não conseguiu reservar nem interpretar o valor existente.
        return new InProgress();
    }

    @Override
    public void storeResponse(IdempotencyKey key, String token, TransferResponse response) {
        store(key, token, STATE_COMPLETED, "response", response);
    }

    @Override
    public void storeFailure(IdempotencyKey key, String token, Failure failure) {
        store(key, token, STATE_FAILED, "failure", failure);
    }

    @Override
    public void release(IdempotencyKey key, String token) {
        String redisKey = redisKey(key);
        Long removed = redisTemplate.execute(RELEASE_SCRIPT, List.of(redisKey), token);
        log.debug("Released idempotency reservation for owner: {} (removed: {})", key.ownerId(), removed);
    }

    private void store(IdempotencyKey key, String token, String state, String payloadField, Object payload) {
        String redisKey = redisKey(key);
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("state", state);
            root.put(FIELD_OWNER, key.ownerId().toString());
            root.set(payloadField, objectMapper.valueToTree(payload));
            String value = objectMapper.writeValueAsString(root);

            // Compare-and-set: só substitui a reserva PROCESSING desta requisição.
            // ARGV[1] = token da reserva, ARGV[2] = valor final, ARGV[3] = TTL em ms.
            Long stored = redisTemplate.execute(STORE_SCRIPT, List.of(redisKey),
                    token, value, String.valueOf(ttlMillis()));
            if (stored == null || stored == 0L) {
                log.warn("Idempotency reservation was no longer owned when storing outcome for owner: {}",
                        key.ownerId());
            } else {
                log.debug("Stored idempotency {} outcome for owner: {} (TTL: {}h)",
                        state, key.ownerId(), ttlHours);
            }
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize idempotency outcome for owner: {}", key.ownerId(), e);
            throw new IllegalStateException("Falha ao serializar desfecho de idempotência", e);
        }
    }

    private ReservationResult parseCachedValue(String cached, IdempotencyKey key) throws JsonProcessingException {
        JsonNode node = objectMapper.readTree(cached);

        // Defesa em profundidade: o payload precisa pertencer ao mesmo dono.
        JsonNode owner = node.get(FIELD_OWNER);
        if (owner == null || !key.ownerId().toString().equals(owner.asText())) {
            log.warn("Discarding idempotency value owned by another principal for owner: {}", key.ownerId());
            return null;
        }

        String state = node.path("state").asText("");

        return switch (state) {
            case STATE_PROCESSING -> new InProgress();
            case STATE_COMPLETED -> {
                JsonNode responseNode = node.get("response");
                if (responseNode == null || responseNode.isNull()) {
                    yield null;
                }
                yield new CachedSuccess(objectMapper.treeToValue(responseNode, TransferResponse.class));
            }
            case STATE_FAILED -> {
                JsonNode failureNode = node.get("failure");
                if (failureNode == null || failureNode.isNull()) {
                    yield null;
                }
                yield new CachedFailure(objectMapper.treeToValue(failureNode, Failure.class));
            }
            default -> null;
        };
    }

    private String processingPayload(IdempotencyKey key, String token) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("state", STATE_PROCESSING);
        root.put("token", token);
        root.put(FIELD_OWNER, key.ownerId().toString());
        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao serializar reserva de idempotência", e);
        }
    }

    private Duration processingTtl() {
        return Duration.ofMinutes(processingTtlMinutes);
    }

    private long ttlMillis() {
        return Duration.ofHours(ttlHours).toMillis();
    }

    /**
     * Namespace da chave: sempre inclui o dono da operação.
     */
    private String redisKey(IdempotencyKey key) {
        return keyPrefix + key.scoped();
    }
}
