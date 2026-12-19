package com.instantpay.core.infrastructure.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Deduplicação do envio de e-mails de notificação.
 *
 * <p>A entrega no broker é at-least-once: se o consumer envia o e-mail e falha
 * antes do ack, a mensagem é reprocessada e o e-mail seria duplicado. Esta
 * serviço reserva uma chave por (evento, destinatário) de forma atômica
 * ({@code SET NX}) antes do envio; se a reserva já existe, o envio é ignorado.
 *
 * <p>Se o envio falhar, a reserva é liberada (compare-and-set por token) para
 * que a próxima tentativa possa reenviar.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationDeduplicationService {

    private static final String KEY_PREFIX = "notif:email:sent:";

    /**
     * Remove a reserva somente se ela ainda pertencer ao token informado.
     */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('get', KEYS[1]); "
                    + "if v and v == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class
    );

    private final StringRedisTemplate redisTemplate;

    @Value("${app.notification.dedup-ttl-hours:24}")
    private long ttlHours;

    /**
     * Tenta reservar o envio do e-mail.
     *
     * @param eventId    identificador do evento (chave lógica do envio)
     * @param recipient  destinatário
     * @return token da reserva, ou {@code null} se o e-mail já foi enviado
     */
    public String tryReserve(String eventId, String recipient) {
        String redisKey = KEY_PREFIX + eventId + ":" + recipient;
        String token = UUID.randomUUID().toString();

        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(redisKey, token, ttl());
        if (Boolean.TRUE.equals(acquired)) {
            return token;
        }

        log.info("Skipping duplicate notification email: event={} recipient={}", eventId, recipient);
        return null;
    }

    /**
     * Libera a reserva após falha no envio, permitindo nova tentativa.
     */
    public void release(String eventId, String recipient, String token) {
        String redisKey = KEY_PREFIX + eventId + ":" + recipient;
        Long removed = redisTemplate.execute(RELEASE_SCRIPT, List.of(redisKey), token);
        log.debug("Released notification email reservation: event={} recipient={} (removed: {})",
                eventId, recipient, removed);
    }

    private Duration ttl() {
        return Duration.ofHours(ttlHours);
    }
}
