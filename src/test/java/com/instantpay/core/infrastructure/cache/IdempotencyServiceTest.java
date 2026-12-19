package com.instantpay.core.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.instantpay.core.application.dto.IdempotencyKey;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.out.IdempotencyPort;
import com.instantpay.core.domain.model.TransferStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes do {@link IdempotencyService} (Redis).
 *
 * <p>Cobre o item 7 (idempotência atômica):
 * <ul>
 *   <li>Reserva atômica via SET NX EX com TTL de processamento</li>
 *   <li>Leitura de sucesso/falha cacheados</li>
 *   <li>Chave em processamento retorna conflito</li>
 *   <li>Liberação segura somente com o token da reserva</li>
 *   <li>Cache corrompido é descartado e a reserva refeita</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("IdempotencyService - Cache Redis")
class IdempotencyServiceTest {

    private static final String KEY_PREFIX = "idem:";
    private static final long TTL_HOURS = 24L;
    private static final long PROCESSING_TTL_MINUTES = 5L;
    private static final UUID TEST_OWNER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private IdempotencyService idempotencyService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        idempotencyService = new IdempotencyService(redisTemplate, objectMapper);
        ReflectionTestUtils.setField(idempotencyService, "keyPrefix", KEY_PREFIX);
        ReflectionTestUtils.setField(idempotencyService, "ttlHours", TTL_HOURS);
        ReflectionTestUtils.setField(idempotencyService, "processingTtlMinutes", PROCESSING_TTL_MINUTES);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    @DisplayName("Deve reservar a chave atomicamente com SET NX e TTL de processamento")
    void shouldReserveAtomicallyWithProcessingTtl() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-1");
        when(valueOperations.setIfAbsent(eq(KEY_PREFIX + key.scoped()), anyString(), eq(Duration.ofMinutes(5))))
                .thenReturn(true);

        // When
        IdempotencyPort.ReservationResult result = idempotencyService.tryReserve(key);

        // Then
        assertThat(result).isInstanceOf(IdempotencyPort.Acquired.class);
        assertThat(((IdempotencyPort.Acquired) result).token()).isNotBlank();

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).setIfAbsent(eq(KEY_PREFIX + key.scoped()), payloadCaptor.capture(),
                eq(Duration.ofMinutes(5)));
        assertThat(payloadCaptor.getValue())
                .contains("\"state\":\"PROCESSING\"")
                .contains("\"token\"");
    }

    @Test
    @DisplayName("Deve retornar em processamento quando outra requisição detém a reserva")
    void shouldReturnInProgressWhenKeyIsReserved() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-2");
        when(valueOperations.setIfAbsent(eq(KEY_PREFIX + key.scoped()), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(valueOperations.get(KEY_PREFIX + key.scoped()))
                .thenReturn("{\"state\":\"PROCESSING\",\"token\":\"outra-requisicao\",\"ownerId\":\"" + TEST_OWNER_ID + "\"}");

        // When
        IdempotencyPort.ReservationResult result = idempotencyService.tryReserve(key);

        // Then
        assertThat(result).isInstanceOf(IdempotencyPort.InProgress.class);
    }

    @Test
    @DisplayName("Deve retornar a resposta cacheada de uma transferência concluída")
    void shouldReturnCachedSuccess() throws Exception {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-3");
        TransferResponse cachedResponse = new TransferResponse(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "Teste", TransferStatus.COMPLETED,
                "txn-123", "APPROVED", 10,
                new BigDecimal("400.00"), new BigDecimal("100.00"),
                Instant.now(), Instant.now()
        );
        String payload = objectMapper.createObjectNode()
                .put("state", "COMPLETED")
                .put("ownerId", TEST_OWNER_ID.toString())
                .set("response", objectMapper.valueToTree(cachedResponse))
                .toString();

        when(valueOperations.setIfAbsent(eq(KEY_PREFIX + key.scoped()), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(valueOperations.get(KEY_PREFIX + key.scoped())).thenReturn(payload);

        // When
        IdempotencyPort.ReservationResult result = idempotencyService.tryReserve(key);

        // Then
        assertThat(result).isInstanceOf(IdempotencyPort.CachedSuccess.class);
        TransferResponse response = ((IdempotencyPort.CachedSuccess) result).response();
        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(response.antifraudReason()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("Deve retornar a falha cacheada com tipo, código e mensagem")
    void shouldReturnCachedFailure() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-4");
        String payload = """
                {
                  "state": "FAILED",
                  "ownerId": "%s",
                  "failure": {
                    "errorCode": "ANTIFRAUD_REJECTED",
                    "message": "Transferência negada pelo antifraude. Motivo: HIGH_RISK, Risk Score: 95",
                    "antifraudTransactionId": "txn-9",
                    "reason": "HIGH_RISK",
                    "riskScore": 95
                  }
                }
                """.formatted(TEST_OWNER_ID);

        when(valueOperations.setIfAbsent(eq(KEY_PREFIX + key.scoped()), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(valueOperations.get(KEY_PREFIX + key.scoped())).thenReturn(payload);

        // When
        IdempotencyPort.ReservationResult result = idempotencyService.tryReserve(key);

        // Then
        assertThat(result).isInstanceOf(IdempotencyPort.CachedFailure.class);
        IdempotencyPort.Failure failure = ((IdempotencyPort.CachedFailure) result).failure();
        assertThat(failure.errorCode()).isEqualTo("ANTIFRAUD_REJECTED");
        assertThat(failure.reason()).isEqualTo("HIGH_RISK");
        assertThat(failure.riskScore()).isEqualTo(95);
        assertThat(failure.antifraudTransactionId()).isEqualTo("txn-9");
        assertThat(failure.message()).contains("Risk Score: 95");
    }

    @Test
    @DisplayName("Deve liberar a reserva somente quando o token é da própria requisição")
    void shouldReleaseReservationByToken() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-5");
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(KEY_PREFIX + key.scoped())), anyString()))
                .thenReturn(1L);

        // When
        idempotencyService.release(key, "meu-token");

        // Then
        @SuppressWarnings("unchecked")
        ArgumentCaptor<RedisScript<Long>> scriptCaptor =
                (ArgumentCaptor<RedisScript<Long>>) (ArgumentCaptor<?>) ArgumentCaptor.forClass(RedisScript.class);
        verify(redisTemplate).execute(scriptCaptor.capture(), eq(List.of(KEY_PREFIX + key.scoped())), eq("meu-token"));
        assertThat(scriptCaptor.getValue().getScriptAsString())
                .contains("obj['token'] == ARGV[1]")
                .contains("redis.call('del', KEYS[1])");
    }

    @Test
    @DisplayName("Deve gravar a resposta com TTL final e compare-and-set do token")
    void shouldStoreResponseWithFinalTtl() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-6");
        TransferResponse response = new TransferResponse(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "Teste", TransferStatus.COMPLETED,
                "txn-123", "APPROVED", 10,
                new BigDecimal("400.00"), new BigDecimal("100.00"),
                Instant.now(), Instant.now()
        );
        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString(), anyString(), anyString()))
                .thenReturn(1L);

        // When
        idempotencyService.storeResponse(key, "token-6", response);

        // Then
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of(KEY_PREFIX + key.scoped())),
                eq("token-6"), payloadCaptor.capture(),
                eq(String.valueOf(Duration.ofHours(TTL_HOURS).toMillis())));
        assertThat(payloadCaptor.getValue())
                .contains("\"state\":\"COMPLETED\"")
                .contains("\"antifraudReason\":\"APPROVED\"");
    }

    @Test
    @DisplayName("Deve gravar a falha com o código de erro preservado")
    void shouldStoreFailure() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-7");
        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString(), anyString(), anyString()))
                .thenReturn(1L);

        // When
        idempotencyService.storeFailure(key, "token-7", new IdempotencyPort.Failure(
                "ANTIFRAUD_TIMEOUT", "Timeout ao consultar antifraude (2000 ms)", null, null, null));

        // Then
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of(KEY_PREFIX + key.scoped())),
                eq("token-7"), payloadCaptor.capture(),
                eq(String.valueOf(Duration.ofHours(TTL_HOURS).toMillis())));
        assertThat(payloadCaptor.getValue())
                .contains("\"state\":\"FAILED\"")
                .contains("\"errorCode\":\"ANTIFRAUD_TIMEOUT\"");
    }

    @Test
    @DisplayName("Deve descartar cache corrompido e reservar a chave novamente")
    void shouldDiscardCorruptedCacheAndReserveAgain() {
        // Given
        IdempotencyKey key = new IdempotencyKey(TEST_OWNER_ID, "key-8");
        when(valueOperations.setIfAbsent(eq(KEY_PREFIX + key.scoped()), anyString(), any(Duration.class)))
                .thenReturn(false, true);
        when(valueOperations.get(KEY_PREFIX + key.scoped())).thenReturn("cache-corrompido");

        // When
        IdempotencyPort.ReservationResult result = idempotencyService.tryReserve(key);

        // Then
        assertThat(result).isInstanceOf(IdempotencyPort.Acquired.class);
        verify(redisTemplate).delete(KEY_PREFIX + key.scoped());
    }
}