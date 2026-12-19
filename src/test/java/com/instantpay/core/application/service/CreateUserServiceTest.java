package com.instantpay.core.application.service;

import com.instantpay.core.application.port.in.CreateUserUseCase;
import com.instantpay.core.application.port.out.OutboxPort;
import com.instantpay.core.domain.event.UserCreatedEvent;
import com.instantpay.core.domain.exception.InvalidDocumentException;
import com.instantpay.core.domain.exception.UserAlreadyExistsException;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.UserRepository;
import com.instantpay.core.domain.repository.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Testes unitários para CreateUserService.
 *
 * Cobre: sucesso, duplicidade de documento/email, validação de formato CPF/CNPJ,
 * hash de senha, criação automática de wallet e enfileiramento do evento na outbox.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CreateUserService - Testes Unitários")
class CreateUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private OutboxPort outboxPort;

    private CreateUserService createUserService;

    @BeforeEach
    void setUp() {
        createUserService = new CreateUserService(
                userRepository, walletRepository, passwordEncoder, outboxPort);
    }

    @Nested
    @DisplayName("Cenários de Sucesso")
    class SuccessCases {

        @Test
        @DisplayName("Deve criar usuário COMMON (CPF) com wallet zerada")
        void shouldCreateCommonUserWithZeroBalanceWallet() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );

            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashed_password");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User user = inv.getArgument(0);
                user.setId(UUID.randomUUID());
                return user;
            });
            when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> {
                Wallet wallet = inv.getArgument(0);
                wallet.setId(UUID.randomUUID());
                return wallet;
            });

            // When
            var response = createUserService.execute(command);

            // Then
            assertThat(response.id()).isNotNull();
            assertThat(response.document()).isEqualTo("12345678901");
            assertThat(response.email()).isEqualTo("joao@email.com");
            assertThat(response.fullName()).isEqualTo("João Silva");
            assertThat(response.type()).isEqualTo(UserType.COMMON);
            assertThat(response.active()).isTrue();
            assertThat(response.wallet().balance()).isEqualByComparingTo(BigDecimal.ZERO);

            verify(userRepository).save(any(User.class));
            verify(walletRepository).save(any(Wallet.class));

            // O evento deve ser enfileirado na outbox (publicado ao broker após o commit)
            verify(outboxPort).enqueue(any(UserCreatedEvent.class),
                    eq(OutboxPort.Destination.USER_CREATED));
        }

        @Test
        @DisplayName("Deve criar usuário MERCHANT (CNPJ) com wallet zerada")
        void shouldCreateMerchantUserWithZeroBalanceWallet() {
            // Given
            CreateUserUseCase.CreateMerchantUserCommand command = new CreateUserUseCase.CreateMerchantUserCommand(
                    "12345678000195", "loja@email.com", "Loja do João", "Senha@123"
            );

            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashed_password");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User user = inv.getArgument(0);
                user.setId(UUID.randomUUID());
                return user;
            });
            when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> {
                Wallet wallet = inv.getArgument(0);
                wallet.setId(UUID.randomUUID());
                return wallet;
            });

            // When
            var response = createUserService.execute(command);

            // Then
            assertThat(response.type()).isEqualTo(UserType.MERCHANT);
            assertThat(response.wallet().balance()).isEqualByComparingTo(BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("Cenários de Erro - Duplicidade")
    class DuplicateErrors {

        @Test
        @DisplayName("Deve lançar exceção quando documento já existe")
        void shouldThrowWhenDocumentAlreadyExists() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument("12345678901")).thenReturn(true);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(UserAlreadyExistsException.class)
                    .hasMessageContaining("documento");

            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve lançar exceção quando email já existe")
        void shouldThrowWhenEmailAlreadyExists() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail("joao@email.com")).thenReturn(true);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(UserAlreadyExistsException.class)
                    .hasMessageContaining("e-mail");
        }
    }

    @Nested
    @DisplayName("Cenários de Erro - Validação de Documento")
    class DocumentValidationErrors {

        @Test
        @DisplayName("Deve rejeitar CPF com tamanho inválido")
        void shouldRejectInvalidCpfLength() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "1234567890", "joao@email.com", "João Silva", "Senha@123" // 10 dígitos
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(InvalidDocumentException.class)
                    .hasMessageContaining("CPF deve ter 11 dígitos");
        }

        @Test
        @DisplayName("Deve rejeitar CNPJ com tamanho inválido")
        void shouldRejectInvalidCnpjLength() {
            // Given
            CreateUserUseCase.CreateMerchantUserCommand command = new CreateUserUseCase.CreateMerchantUserCommand(
                    "1234567800019", "loja@email.com", "Loja", "Senha@123" // 13 dígitos
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(InvalidDocumentException.class)
                    .hasMessageContaining("CNPJ deve ter 14 dígitos");
        }

        @Test
        @DisplayName("Deve rejeitar documento com caracteres não numéricos")
        void shouldRejectNonNumericDocument() {
            // Given - 11 caracteres (tamanho válido de CPF) mas com letra
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "1234567890A", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(InvalidDocumentException.class)
                    .hasMessageContaining("apenas números");
        }

        @Test
        @DisplayName("Deve rejeitar documento com dígitos repetidos (ex: 11111111111)")
        void shouldRejectRepeatedDigitsDocument() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "11111111111", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(InvalidDocumentException.class)
                    .hasMessageContaining("sequência de dígitos iguais");
        }
    }

    @Nested
    @DisplayName("Verificações de Interações")
    class InteractionVerifications {

        @Test
        @DisplayName("Deve chamar passwordEncoder.encode uma vez")
        void shouldEncodePasswordOnce() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode("Senha@123")).thenReturn("hashed");
            when(userRepository.save(any())).thenAnswer(inv -> {
                User user = inv.getArgument(0);
                user.setId(UUID.randomUUID());
                return user;
            });
            when(walletRepository.save(any())).thenAnswer(inv -> {
                Wallet wallet = inv.getArgument(0);
                wallet.setId(UUID.randomUUID());
                return wallet;
            });

            // When
            createUserService.execute(command);

            // Then
            verify(passwordEncoder, times(1)).encode("Senha@123");
        }

        @Test
        @DisplayName("Deve enfileirar UserCreatedEvent com correlationId na outbox")
        void shouldQueueUserCreatedEventWithCorrelationId() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashed");
            when(userRepository.save(any())).thenAnswer(inv -> {
                User user = inv.getArgument(0);
                user.setId(UUID.randomUUID());
                return user;
            });
            when(walletRepository.save(any())).thenAnswer(inv -> {
                Wallet wallet = inv.getArgument(0);
                wallet.setId(UUID.randomUUID());
                return wallet;
            });

            ArgumentCaptor<UserCreatedEvent> eventCaptor =
                    ArgumentCaptor.forClass(UserCreatedEvent.class);

            // When
            createUserService.execute(command);

            // Then
            verify(outboxPort).enqueue(eventCaptor.capture(), eq(OutboxPort.Destination.USER_CREATED));
            UserCreatedEvent event = eventCaptor.getValue();
            assertThat(event.correlationId()).isNotNull();
            assertThat(event.userId()).isNotNull();
            assertThat(event.walletId()).isNotNull();
            assertThat(event.email()).isEqualTo("joao@email.com");
        }

        @Test
        @DisplayName("Falha ao enfileirar na outbox deve reverter o cadastro (atomicidade)")
        void shouldPropagateOutboxFailure() {
            // Given
            CreateUserUseCase.CreateCommonUserCommand command = new CreateUserUseCase.CreateCommonUserCommand(
                    "12345678901", "joao@email.com", "João Silva", "Senha@123"
            );
            when(userRepository.existsByDocument(anyString())).thenReturn(false);
            when(userRepository.existsByEmail(anyString())).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hashed");
            when(userRepository.save(any())).thenAnswer(inv -> {
                User user = inv.getArgument(0);
                user.setId(UUID.randomUUID());
                return user;
            });
            when(walletRepository.save(any())).thenAnswer(inv -> {
                Wallet wallet = inv.getArgument(0);
                wallet.setId(UUID.randomUUID());
                return wallet;
            });
            doThrow(new IllegalStateException("falha ao gravar outbox"))
                    .when(outboxPort).enqueue(any(UserCreatedEvent.class), any(OutboxPort.Destination.class));

            // When & Then - a falha na outbox propaga e a transação é revertida
            assertThatThrownBy(() -> createUserService.execute(command))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("falha ao gravar outbox");
        }
    }
}