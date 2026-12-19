package com.instantpay.core.infrastructure.cache;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes da {@link NotificationDeduplicationService}: reserva atômica do envio
 * de e-mail e liberação em caso de falha.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("NotificationDeduplicationService - Deduplicação de E-mail")
class NotificationDeduplicationServiceTest {

    private static final String EVENT_ID = "event-123";
    private static final String RECIPIENT = "payer@email.com";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private NotificationDeduplicationService service;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        service = new NotificationDeduplicationService(redisTemplate);
        ReflectionTestUtils.setField(service, "ttlHours", 24L);
    }

    @Test
    @DisplayName("Deve reservar o envio com SET NX quando o e-mail ainda não foi enviado")
    void shouldReserveWhenNotSentYet() {
        // Given
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        // When
        String token = service.tryReserve(EVENT_ID, RECIPIENT);

        // Then
        assertThat(token).isNotNull();
        verify(valueOperations).setIfAbsent(
                eq("notif:email:sent:" + EVENT_ID + ":" + RECIPIENT),
                anyString(),
                eq(Duration.ofHours(24)));
    }

    @Test
    @DisplayName("Deve retornar null quando o e-mail já foi enviado")
    void shouldReturnNullWhenAlreadySent() {
        // Given
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        // When
        String token = service.tryReserve(EVENT_ID, RECIPIENT);

        // Then
        assertThat(token).isNull();
    }

    @Test
    @DisplayName("Deve liberar a reserva com compare-and-set pelo token")
    void shouldReleaseReservationByToken() {
        // Given
        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(1L);

        // When
        service.release(EVENT_ID, RECIPIENT, "token-abc");

        // Then
        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of("notif:email:sent:" + EVENT_ID + ":" + RECIPIENT)),
                eq("token-abc"));
    }
}
