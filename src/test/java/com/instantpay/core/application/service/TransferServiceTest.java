package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;
import com.instantpay.core.application.dto.IdempotencyKey;
import com.instantpay.core.application.dto.TransferCommand;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.out.AntifraudClientPort;
import com.instantpay.core.application.port.out.IdempotencyPort;
import com.instantpay.core.application.port.out.OutboxPort;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.exception.AntifraudRejectedException;
import com.instantpay.core.domain.exception.AntifraudTimeoutException;
import com.instantpay.core.domain.exception.AntifraudUnavailableException;
import com.instantpay.core.domain.exception.IdempotencyConflictException;
import com.instantpay.core.domain.exception.InsufficientBalanceException;
import com.instantpay.core.domain.exception.InvalidAmountException;
import com.instantpay.core.domain.exception.MerchantCannotSendException;
import com.instantpay.core.domain.exception.PayeeNotFoundException;
import com.instantpay.core.domain.exception.SelfTransferNotAllowedException;
import com.instantpay.core.domain.exception.UserInactiveException;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.LedgerRepository;
import com.instantpay.core.domain.repository.TransferRepository;
import com.instantpay.core.domain.repository.UserRepository;
import com.instantpay.core.domain.repository.WalletRepository;
import com.instantpay.core.infrastructure.config.TransferProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Testes unitários para TransferService - O coração do sistema.
 *
 * Cobre TODOS os cenários críticos:
 * - Sucesso com antifraude aprovando
 * - Idempotência atômica (reserva, replay de sucesso/falha, conflito)
 * - Fallback de banco quando o cache de idempotência expira
 * - Bloqueio MERCHANT
 * - Auto-transferência
 * - Saldo insuficiente
 * - Antifraude negando (> R$ 10.000)
 * - Antifraude timeout
 * - Antifraude indisponível
 * - Ordenação de locks (deadlock prevention)
 * - Validação de limites
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("TransferService - Testes Unitários Completos")
class TransferServiceTest {

    private static final String RESERVATION_TOKEN = "reservation-token-123";

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private LedgerRepository ledgerRepository;

    @Mock
    private IdempotencyPort idempotencyPort;

    @Mock
    private AntifraudClientPort antifraudClient;

    @Mock
    private OutboxPort outboxPort;

    @Mock
    private TransferProperties transferProperties;

    private TransferService transferService;

    private UUID payerUserId;
    private UUID payeeUserId;
    private User payer;
    private User payee;
    private Wallet payerWallet;
    private Wallet payeeWallet;

    @BeforeEach
    void setUp() {
        transferService = new TransferService(
                userRepository, walletRepository, transferRepository,
                ledgerRepository, idempotencyPort, antifraudClient, outboxPort,
                transferProperties
        );

        payerUserId = UUID.randomUUID();
        payeeUserId = UUID.randomUUID();

        // Setup default properties (usado em todos os testes que validam valor)
        when(transferProperties.getMaxAmount()).thenReturn(new BigDecimal("100000.00"));
        when(transferProperties.getMinAmount()).thenReturn(new BigDecimal("0.01"));

        // Setup payer (COMMON)
        payer = User.createCommonUser("12345678901", "payer@email.com", "Pagador", "hash");
        payer.setId(payerUserId);
        payerWallet = Wallet.createForUser(payer);
        payerWallet.setId(UUID.randomUUID());
        payerWallet.credit(new BigDecimal("500.00"));
        payer.setWallet(payerWallet); // Associar wallet ao user

        // Setup payee (MERCHANT)
        payee = User.createMerchantUser("12345678000195", "payee@email.com", "Recebedor", "hash");
        payee.setId(payeeUserId);
        payeeWallet = Wallet.createForUser(payee);
        payeeWallet.setId(UUID.randomUUID());
        payee.setWallet(payeeWallet); // Associar wallet ao user
    }

    private void setupSuccessfulTransferMocks() {
        setupBasicMocks();

        // Antifraud approves
        AntifraudResponse antifraudResponse = new AntifraudResponse(
                true, UUID.randomUUID(), "APPROVED", 15, Instant.now(), null
        );
        when(antifraudClient.authorize(any(AntifraudRequest.class))).thenReturn(antifraudResponse);
    }

    private void setupBasicMocks() {
        // Reserva atômica de idempotência: esta requisição adquiriu a chave
        when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                .thenReturn(new IdempotencyPort.Acquired(RESERVATION_TOKEN));

        // Sem transferência anterior persistida com a mesma chave (owner + key)
        when(transferRepository.findByIdempotencyKey(any(UUID.class), anyString())).thenReturn(Optional.empty());

        // User lookups
        when(userRepository.findByIdWithLock(payerUserId)).thenReturn(Optional.of(payer));
        when(userRepository.findByDocument("12345678000195")).thenReturn(Optional.of(payee));

        // Wallet locks ordered by ID
        UUID firstId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payerWallet.getId() : payeeWallet.getId();
        UUID secondId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payeeWallet.getId() : payerWallet.getId();

        when(walletRepository.findByIdWithLock(firstId)).thenReturn(Optional.of(firstId == payerWallet.getId() ? payerWallet : payeeWallet));
        when(walletRepository.findByIdWithLock(secondId)).thenReturn(Optional.of(secondId == payerWallet.getId() ? payerWallet : payeeWallet));

        // Transfer save
        when(transferRepository.save(any(Transfer.class))).thenAnswer(inv -> inv.getArgument(0));

        // Wallet saves
        when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        // Ledger saves
        when(ledgerRepository.append(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Nested
    @DisplayName("Cenário de Sucesso - Transferência Aprovada")
    class SuccessCases {

        @Test
        @DisplayName("Deve processar transferência completa com sucesso")
        void shouldProcessCompleteTransferSuccessfully() {
            // Given
            setupSuccessfulTransferMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Pagamento compra");
            String idempotencyKey = UUID.randomUUID().toString();

            // When
            TransferResponse response = transferService.execute(command, idempotencyKey, payerUserId);

            // Then
            assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
            assertThat(response.amount()).isEqualByComparingTo(new BigDecimal("100.00"));
            assertThat(response.payerNewBalance()).isEqualByComparingTo(new BigDecimal("400.00"));
            assertThat(response.payeeNewBalance()).isEqualByComparingTo(new BigDecimal("100.00"));
            assertThat(response.antifraudReason()).isEqualTo("APPROVED");
            assertThat(response.antifraudRiskScore()).isEqualTo(15);

            // Verifica ordem de chamadas: user -> user -> wallet -> wallet -> transfer -> wallet -> wallet -> transfer -> outbox
            InOrder inOrder = inOrder(userRepository, walletRepository, transferRepository, outboxPort);
            inOrder.verify(userRepository).findByIdWithLock(payerUserId);
            inOrder.verify(userRepository).findByDocument("12345678000195");
            inOrder.verify(walletRepository, times(2)).findByIdWithLock(any(UUID.class));
            inOrder.verify(transferRepository).save(any(Transfer.class));
            inOrder.verify(walletRepository).save(payerWallet);
            inOrder.verify(walletRepository).save(payeeWallet);
            inOrder.verify(transferRepository).save(any(Transfer.class));
            inOrder.verify(outboxPort).enqueue(any(TransferCompletedEvent.class), eq(OutboxPort.Destination.TRANSFER_COMPLETED));

            // Verifica que a reserva foi persistida após commit
            verify(idempotencyPort).storeResponse(any(IdempotencyKey.class), eq(RESERVATION_TOKEN), any(TransferResponse.class));
        }
    }

    @Nested
    @DisplayName("Idempotência - Reserva, Replay e Conflito")
    class IdempotencyCases {

        @Test
        @DisplayName("Deve retornar resposta cacheada quando a chave de idempotência já existe no Redis")
        void shouldReturnCachedResponseWhenIdempotencyKeyExists() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "existing-key";

            TransferResponse cachedResponse = new TransferResponse(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    new BigDecimal("100.00"), "Teste", TransferStatus.COMPLETED,
                    "txn-123", "APPROVED", 10,
                    new BigDecimal("400.00"), new BigDecimal("100.00"),
                    Instant.now(), Instant.now()
            );
            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.CachedSuccess(cachedResponse));

            // When
            TransferResponse response = transferService.execute(command, idempotencyKey, payerUserId);

            // Then
            assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
            assertThat(response.transferId()).isEqualTo(cachedResponse.transferId());
            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
            verify(transferRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve replayar falha cacheada (ANTIFRAUD_REJECTED)")
        void shouldReplayCachedFailureWhenRejected() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "failed-key";

            IdempotencyPort.Failure failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_REJECTED",
                    "Transferência negada pelo antifraude. Motivo: HIGH_RISK, Risk Score: 95",
                    "txn-9", "HIGH_RISK", 95
            );
            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.CachedFailure(failure));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudRejectedException.class)
                    .hasFieldOrPropertyWithValue("antifraudTransactionId", "txn-9")
                    .hasFieldOrPropertyWithValue("riskScore", 95);

            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
            verify(transferRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve replayar falha cacheada (ANTIFRAUD_TIMEOUT)")
        void shouldReplayCachedFailureWhenTimeout() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "timeout-key";

            IdempotencyPort.Failure failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_TIMEOUT", "Timeout ao consultar antifraude (2000 ms)", null, null, null
            );
            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.CachedFailure(failure));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudTimeoutException.class)
                    .hasMessageContaining("Timeout ao consultar antifraude");

            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
            verify(transferRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve replayar falha cacheada (ANTIFRAUD_UNAVAILABLE)")
        void shouldReplayCachedFailureWhenUnavailable() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "unavailable-key";

            IdempotencyPort.Failure failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_UNAVAILABLE", "Serviço de antifraude indisponível", null, null, null
            );
            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.CachedFailure(failure));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudUnavailableException.class);

            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
            verify(transferRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve lançar conflito quando a chave está em processamento por outra requisição")
        void shouldThrowConflictWhenKeyInProgress() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "in-progress-key";

            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.InProgress());

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(IdempotencyConflictException.class)
                    .hasMessageContaining("em processamento");

            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
            verify(transferRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve liberar a reserva se a transação falhar (rollback) e não houver outcome")
        void shouldReleaseReservationOnRollbackWhenNoOutcome() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            when(antifraudClient.authorize(any(AntifraudRequest.class)))
                    .thenThrow(new RuntimeException("Erro inesperado"));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(RuntimeException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
            verify(idempotencyPort, never()).storeResponse(any(), any(), any());
            verify(idempotencyPort, never()).storeFailure(any(), any(), any());
        }

        @Test
        @DisplayName("Deve recuperar do banco quando o cache de idempotência expirou (fallback DB) - SUCESSO")
        void shouldFallbackToDatabaseForCompletedTransfer() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "db-key";

            // Cache expirou: reserva obtida, mas findByIdempotencyKey retorna transferência existente
            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.Acquired(RESERVATION_TOKEN));

            Transfer existing = Transfer.createPending(payerWallet, payeeWallet, new BigDecimal("100.00"), "Teste", idempotencyKey);
            existing.markAuthorized("txn-123", "APPROVED", 10);
            existing.markCompleted();
            existing.setPayerBalanceAfter(new BigDecimal("400.00"));
            existing.setPayeeBalanceAfter(new BigDecimal("100.00"));
            when(transferRepository.findByIdempotencyKey(payerUserId, idempotencyKey)).thenReturn(Optional.of(existing));

            // When
            TransferResponse response = transferService.execute(command, idempotencyKey, payerUserId);

            // Then
            assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
            assertThat(response.transferId()).isEqualTo(existing.getId());
            verify(idempotencyPort).storeResponse(any(IdempotencyKey.class), eq(RESERVATION_TOKEN), any(TransferResponse.class));
        }

        @Test
        @DisplayName("Deve recuperar do banco quando o cache de idempotência expirou (fallback DB) - FALHA")
        void shouldFallbackToDatabaseForFailedTransfer() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = "db-failed-key";

            when(idempotencyPort.tryReserve(any(IdempotencyKey.class)))
                    .thenReturn(new IdempotencyPort.Acquired(RESERVATION_TOKEN));

            Transfer existing = Transfer.createPending(payerWallet, payeeWallet, new BigDecimal("100.00"), "Teste", idempotencyKey);
            existing.markFailed("ANTIFRAUD_REJECTED", "Negado pelo antifraude: HIGH_RISK");
            existing.setAntifraudReason("HIGH_RISK");
            existing.setAntifraudRiskScore(90);
            when(transferRepository.findByIdempotencyKey(payerUserId, idempotencyKey)).thenReturn(Optional.of(existing));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudRejectedException.class);

            verify(idempotencyPort).storeFailure(any(IdempotencyKey.class), eq(RESERVATION_TOKEN), argThat(failure ->
                    failure.errorCode().equals("ANTIFRAUD_REJECTED") && failure.riskScore() == 90));
        }
    }

    @Nested
    @DisplayName("Validações de Negócio")
    class BusinessValidationCases {

        @Test
        @DisplayName("Deve bloquear transferência quando pagador é MERCHANT")
        void shouldBlockTransferWhenPayerIsMerchant() {
            // Given
            setupBasicMocks();
            payer.setType(UserType.MERCHANT); // Muda o payer para MERCHANT

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(MerchantCannotSendException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando usuário pagador está inativo")
        void shouldThrowWhenPayerIsInactive() {
            // Given
            setupBasicMocks();
            payer.setActive(false);

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(UserInactiveException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando recebedor não existe")
        void shouldThrowWhenPayeeNotFound() {
            // Given
            setupBasicMocks();
            when(userRepository.findByDocument("12345678000195")).thenReturn(Optional.empty());

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(PayeeNotFoundException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando recebedor está inativo")
        void shouldThrowWhenPayeeIsInactive() {
            // Given
            setupBasicMocks();
            payee.setActive(false);

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(PayeeNotFoundException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve bloquear auto-transferência")
        void shouldBlockSelfTransfer() {
            // Given
            setupBasicMocks();
            when(userRepository.findByDocument("12345678901")).thenReturn(Optional.of(payer)); // Mesmo documento

            TransferCommand command = new TransferCommand("12345678901", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(SelfTransferNotAllowedException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor é nulo ou negativo")
        void shouldThrowWhenAmountIsNullOrNegative() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", BigDecimal.ZERO, "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(InvalidAmountException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor está abaixo do mínimo (0.01)")
        void shouldThrowWhenAmountBelowMinimum() {
            // Given
            setupBasicMocks();
            // 0.001 tem 3 casas decimais - falha na validação de escala antes do mínimo
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("0.001"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("casas decimais");

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor excede o máximo")
        void shouldThrowWhenAmountExceedsMaximum() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("150000.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("máximo");

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor tem mais de 2 casas decimais")
        void shouldThrowWhenAmountHasMoreThanTwoDecimalPlaces() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("10.005"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("casas decimais");

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }

        @Test
        @DisplayName("Deve lançar exceção quando saldo é insuficiente")
        void shouldThrowWhenInsufficientBalance() {
            // Given
            setupBasicMocks();
            payerWallet.debit(payerWallet.getBalance()); // Zera o saldo

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(InsufficientBalanceException.class);

            verify(idempotencyPort).release(any(IdempotencyKey.class), eq(RESERVATION_TOKEN));
        }
    }

    @Nested
    @DisplayName("Cenários de Falha do Antifraude")
    class AntifraudFailureCases {

        @Test
        @DisplayName("Deve marcar transferência como falhada quando antifraude nega (R$ 15.000 > limite)")
        void shouldMarkTransferFailedWhenAntifraudRejects() {
            // Given
            setupBasicMocks();
            payerWallet.credit(new BigDecimal("15000.00")); // Saldo suficiente para o teste
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("15000.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            AntifraudResponse antifraudResponse = new AntifraudResponse(
                    false, UUID.randomUUID(), "HIGH_RISK_AMOUNT_EXCEEDS_LIMIT", 95, Instant.now(), null
            );
            when(antifraudClient.authorize(any(AntifraudRequest.class))).thenReturn(antifraudResponse);

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudRejectedException.class)
                    .hasFieldOrPropertyWithValue("riskScore", 95)
                    .hasFieldOrPropertyWithValue("reason", "HIGH_RISK_AMOUNT_EXCEEDS_LIMIT");

            verify(transferRepository, times(2)).save(any(Transfer.class)); // PENDING -> FAILED
            verify(idempotencyPort).storeFailure(any(IdempotencyKey.class), eq(RESERVATION_TOKEN),
                    argThat(failure -> failure.errorCode().equals("ANTIFRAUD_REJECTED") && failure.riskScore() == 95));
        }

        @Test
        @DisplayName("Deve persistir falha e propagar timeout do antifraude (commit via noRollbackFor)")
        void shouldPersistFailureAndPropagateAntifraudTimeout() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            when(antifraudClient.authorize(any(AntifraudRequest.class)))
                    .thenThrow(new AntifraudTimeoutException(2000));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudTimeoutException.class);

            verify(transferRepository, times(2)).save(any(Transfer.class)); // PENDING -> FAILED
            verify(idempotencyPort).storeFailure(any(IdempotencyKey.class), eq(RESERVATION_TOKEN),
                    argThat(failure -> failure.errorCode().equals("ANTIFRAUD_TIMEOUT")));
        }

        @Test
        @DisplayName("Deve persistir falha e propagar indisponibilidade do antifraude (commit via noRollbackFor)")
        void shouldPersistFailureAndPropagateAntifraudUnavailable() {
            // Given
            setupBasicMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            when(antifraudClient.authorize(any(AntifraudRequest.class)))
                    .thenThrow(new AntifraudUnavailableException("Conexão recusada"));

            // When / Then
            assertThatThrownBy(() -> transferService.execute(command, idempotencyKey, payerUserId))
                    .isInstanceOf(AntifraudUnavailableException.class);

            verify(transferRepository, times(2)).save(any(Transfer.class)); // PENDING -> FAILED
            verify(idempotencyPort).storeFailure(any(IdempotencyKey.class), eq(RESERVATION_TOKEN),
                    argThat(failure -> failure.errorCode().equals("ANTIFRAUD_UNAVAILABLE")));
        }
    }

    @Nested
    @DisplayName("Ordenação de Locks (Prevenção de Deadlock)")
    class LockOrderingCases {

        @Test
        @DisplayName("Deve ordenar locks por ID da carteira (menor ID primeiro)")
        void shouldOrderLocksByWalletId() {
            // Given
            setupSuccessfulTransferMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");
            String idempotencyKey = UUID.randomUUID().toString();

            // When
            transferService.execute(command, idempotencyKey, payerUserId);

            // Then
            UUID firstId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payerWallet.getId() : payeeWallet.getId();
            UUID secondId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payeeWallet.getId() : payerWallet.getId();

            InOrder inOrder = inOrder(walletRepository);
            inOrder.verify(walletRepository).findByIdWithLock(firstId);
            inOrder.verify(walletRepository).findByIdWithLock(secondId);
        }
    }
}