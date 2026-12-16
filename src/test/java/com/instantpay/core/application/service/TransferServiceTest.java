package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;
import com.instantpay.core.application.dto.TransferCommand;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.in.TransferUseCase;
import com.instantpay.core.application.port.out.AntifraudClientPort;
import com.instantpay.core.application.port.out.EventPublisherPort;
import com.instantpay.core.application.port.out.IdempotencyPort;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.exception.*;
import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.model.Wallet;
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
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Testes unitários para TransferService - O coração do sistema.
 *
 * Cobre TODOS os cenários críticos:
 * - Sucesso com antifraude aprovando
 * - Idempotência (Redis)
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

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private IdempotencyPort idempotencyPort;

    @Mock
    private AntifraudClientPort antifraudClient;

    @Mock
    private EventPublisherPort eventPublisher;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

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
                idempotencyPort, antifraudClient, eventPublisher,
                applicationEventPublisher, transferProperties
        );

        payerUserId = UUID.randomUUID();
        payeeUserId = UUID.randomUUID();

        // Setup default properties (usado em todos os testes que validam valor)
        when(transferProperties.getMaxAmount()).thenReturn(new BigDecimal("100000.00"));
        when(transferProperties.getMinAmount()).thenReturn(new BigDecimal("0.01"));

        // Setup payer (COMMON)
        payer = User.createCommonUser("12345678901", "payer@email.com", "Pagador", "hash");
        payer.setId(UUID.randomUUID());
        payerWallet = Wallet.createForUser(payer);
        payerWallet.setId(UUID.randomUUID());
        payerWallet.credit(new BigDecimal("500.00"));
        payer.setWallet(payerWallet); // Associar wallet ao user

        // Setup payee (MERCHANT)
        payee = User.createMerchantUser("12345678000195", "payee@email.com", "Recebedor", "hash");
        payee.setId(UUID.randomUUID());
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
        // Idempotency check returns null (not processed)
        when(idempotencyPort.checkAndStore(anyString())).thenReturn(null);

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

            verify(idempotencyPort).storeResponse(eq(idempotencyKey), any(TransferResponse.class));
            verify(applicationEventPublisher).publishEvent(any(TransferService.TransferCompletedInternalEvent.class));
        }
    }

    @Nested
    @DisplayName("Idempotência (Redis)")
    class IdempotencyCases {

        @Test
        @DisplayName("Deve retornar resposta cacheada quando chave já processada")
        void shouldReturnCachedResponseWhenIdempotencyKeyExists() {
            // Given
            TransferResponse cachedResponse = new TransferResponse(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    new BigDecimal("100.00"), "Teste", TransferStatus.COMPLETED,
                    "txn-123", "APPROVED", 10,
                    new BigDecimal("400.00"), new BigDecimal("100.00"),
                    Instant.now(), Instant.now()
            );
            when(idempotencyPort.checkAndStore("existing-key")).thenReturn(cachedResponse);

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When
            TransferResponse response = transferService.execute(command, "existing-key", payerUserId);

            // Then
            assertThat(response).isSameAs(cachedResponse);
            verify(userRepository, never()).findByIdWithLock(any());
            verify(antifraudClient, never()).authorize(any());
        }
    }

    @Nested
    @DisplayName("Bloqueio de Perfil MERCHANT")
    class MerchantBlockCases {

        @Test
        @DisplayName("Deve rejeitar quando pagador é MERCHANT")
        void shouldRejectWhenPayerIsMerchant() {
            // Given
            User merchantPayer = User.createMerchantUser("12345678000195", "merchant@email.com", "Loja", "hash");
            merchantPayer.setId(UUID.randomUUID());
            when(idempotencyPort.checkAndStore(anyString())).thenReturn(null);
            when(userRepository.findByIdWithLock(payerUserId)).thenReturn(Optional.of(merchantPayer));

            TransferCommand command = new TransferCommand("12345678901", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(MerchantCannotSendException.class);

            verify(antifraudClient, never()).authorize(any());
        }
    }

    @Nested
    @DisplayName("Auto-Transferência (Payer = Payee)")
    class SelfTransferCases {

        @Test
        @DisplayName("Deve rejeitar transferência para si mesmo")
        void shouldRejectSelfTransfer() {
            // Given
            setupSuccessfulTransferMocks();
            // Payee é o mesmo que payer
            when(userRepository.findByDocument("12345678901")).thenReturn(Optional.of(payer));

            TransferCommand command = new TransferCommand("12345678901", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(SelfTransferNotAllowedException.class);
        }
    }

    @Nested
    @DisplayName("Saldo Insuficiente")
    class InsufficientBalanceCases {

        @Test
        @DisplayName("Deve rejeitar quando saldo do pagador é menor que valor")
        void shouldRejectWhenInsufficientBalance() {
            // Given
            payerWallet.debit(new BigDecimal("450.00")); // Saldo fica 50.00
            setupSuccessfulTransferMocks();

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(InsufficientBalanceException.class);
        }
    }

    @Nested
    @DisplayName("Antifraude - Negativa (Valor > R$ 10.000)")
    class AntifraudDeniedCases {

        @Test
        @DisplayName("Deve rejeitar quando antifraude nega por valor alto")
        void shouldRejectWhenAntifraudDeniesHighAmount() {
            // Given
            payerWallet.credit(new BigDecimal("20000.00")); // Saldo suficiente para R$ 15.000
            setupBasicMocks();
            // Antifraud nega
            AntifraudResponse deniedResponse = new AntifraudResponse(
                    false, UUID.randomUUID(), "HIGH_RISK_AMOUNT_EXCEEDS_LIMIT", 95, Instant.now(),
                    "Transfer amount exceeds R$ 10.000,00 threshold"
            );
            when(antifraudClient.authorize(any(AntifraudRequest.class))).thenReturn(deniedResponse);

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("15000.00"), "Valor alto");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(AntifraudRejectedException.class)
                    .satisfies(ex -> {
                        AntifraudRejectedException e = (AntifraudRejectedException) ex;
                        assertThat(e.getReason()).isEqualTo("HIGH_RISK_AMOUNT_EXCEEDS_LIMIT");
                        assertThat(e.getRiskScore()).isEqualTo(95);
                    });

            verify(applicationEventPublisher).publishEvent(any(TransferService.TransferFailedInternalEvent.class));
        }
    }

    @Nested
    @DisplayName("Antifraude - Timeout")
    class AntifraudTimeoutCases {

        @Test
        @DisplayName("Deve propagar AntifraudTimeoutException e marcar transferência como falhada")
        void shouldPropagateTimeoutAndMarkTransferFailed() {
            // Given
            setupBasicMocks();
            when(antifraudClient.authorize(any(AntifraudRequest.class)))
                    .thenThrow(new AntifraudTimeoutException(2000));

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(AntifraudTimeoutException.class);

            ArgumentCaptor<Transfer> transferCaptor = ArgumentCaptor.forClass(Transfer.class);
            verify(transferRepository, times(2)).save(transferCaptor.capture());
            // A última interação deve ter persistido a transferência como FAILED
            assertThat(transferCaptor.getAllValues())
                    .last()
                    .extracting(Transfer::getStatus)
                    .isEqualTo(TransferStatus.FAILED);
            verify(applicationEventPublisher).publishEvent(any(TransferService.TransferFailedInternalEvent.class));
        }
    }

    @Nested
    @DisplayName("Antifraude - Indisponível (Circuit Breaker Aberto)")
    class AntifraudUnavailableCases {

        @Test
        @DisplayName("Deve propagar AntifraudUnavailableException quando serviço indisponível")
        void shouldPropagateUnavailableWhenServiceDown() {
            // Given
            setupBasicMocks();
            when(antifraudClient.authorize(any(AntifraudRequest.class)))
                    .thenThrow(new AntifraudUnavailableException("Service unavailable"));

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(AntifraudUnavailableException.class);

            ArgumentCaptor<Transfer> transferCaptor = ArgumentCaptor.forClass(Transfer.class);
            verify(transferRepository, times(2)).save(transferCaptor.capture());
            // A última interação deve ter persistido a transferência como FAILED
            assertThat(transferCaptor.getAllValues())
                    .last()
                    .extracting(Transfer::getStatus)
                    .isEqualTo(TransferStatus.FAILED);
            verify(applicationEventPublisher).publishEvent(any(TransferService.TransferFailedInternalEvent.class));
        }
    }

    @Nested
    @DisplayName("Validação de Limites")
    class LimitValidationCases {

        @Test
        @DisplayName("Deve rejeitar valor abaixo do mínimo")
        void shouldRejectBelowMinimumAmount() {
            // Given
            setupSuccessfulTransferMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("0.001"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("inferior ao mínimo");
        }

        @Test
        @DisplayName("Deve rejeitar valor acima do máximo")
        void shouldRejectAboveMaximumAmount() {
            // Given
            setupSuccessfulTransferMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("200000.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(InvalidAmountException.class)
                    .hasMessageContaining("excede limite máximo");
        }
    }

    @Nested
    @DisplayName("Deadlock Prevention - Ordenação de Locks")
    class DeadlockPreventionCases {

        @Test
        @DisplayName("Deve buscar carteiras em ordem crescente de ID")
        void shouldLockWalletsInAscendingIdOrder() {
            // Given
            setupSuccessfulTransferMocks();
            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When
            transferService.execute(command, UUID.randomUUID().toString(), payerUserId);

            // Then - Verifica se findByIdWithLock foi chamado em ordem
            InOrder inOrder = inOrder(walletRepository);
            UUID firstId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payerWallet.getId() : payeeWallet.getId();
            UUID secondId = payerWallet.getId().compareTo(payeeWallet.getId()) < 0 ? payeeWallet.getId() : payerWallet.getId();

            inOrder.verify(walletRepository).findByIdWithLock(firstId);
            inOrder.verify(walletRepository).findByIdWithLock(secondId);
        }
    }

    @Nested
    @DisplayName("Usuário Inativo")
    class InactiveUserCases {

        @Test
        @DisplayName("Deve rejeitar quando pagador está inativo")
        void shouldRejectWhenPayerInactive() {
            // Given
            User inactivePayer = User.createCommonUser("11111111111", "inactive@email.com", "Inativo", "hash");
            inactivePayer.setId(UUID.randomUUID());
            inactivePayer.deactivate();
            when(idempotencyPort.checkAndStore(anyString())).thenReturn(null);
            when(userRepository.findByIdWithLock(payerUserId)).thenReturn(Optional.of(inactivePayer));

            TransferCommand command = new TransferCommand("12345678000195", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(UserInactiveException.class);
        }

        @Test
        @DisplayName("Deve rejeitar quando recebedor está inativo")
        void shouldRejectWhenPayeeInactive() {
            // Given
            when(idempotencyPort.checkAndStore(anyString())).thenReturn(null);
            when(userRepository.findByIdWithLock(payerUserId)).thenReturn(Optional.of(payer));
            User inactivePayee = User.createMerchantUser("99999999000199", "inactive@email.com", "Inativo", "hash");
            inactivePayee.setId(UUID.randomUUID());
            inactivePayee.deactivate();
            when(userRepository.findByDocument("99999999000199")).thenReturn(Optional.of(inactivePayee));

            TransferCommand command = new TransferCommand("99999999000199", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(PayeeNotFoundException.class)
                    .hasMessageContaining("inativo");
        }
    }

    @Nested
    @DisplayName("Recebedor Não Encontrado")
    class PayeeNotFoundCases {

        @Test
        @DisplayName("Deve rejeitar quando documento do recebedor não existe")
        void shouldRejectWhenPayeeNotFound() {
            // Given
            when(idempotencyPort.checkAndStore(anyString())).thenReturn(null);
            when(userRepository.findByIdWithLock(payerUserId)).thenReturn(Optional.of(payer));
            when(userRepository.findByDocument("99999999999")).thenReturn(Optional.empty());

            TransferCommand command = new TransferCommand("99999999999", new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> transferService.execute(command, UUID.randomUUID().toString(), payerUserId))
                    .isInstanceOf(PayeeNotFoundException.class);
        }
    }
}