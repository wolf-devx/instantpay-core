package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.DepositCommand;
import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.application.port.in.DepositUseCase;
import com.instantpay.core.domain.exception.InvalidAmountException;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.LedgerRepository;
import com.instantpay.core.domain.repository.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Testes unitários para DepositService.
 *
 * Cobre: sucesso, valor inválido, wallet não encontrada, atualização transacional.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DepositService - Testes Unitários")
class DepositServiceTest {

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private LedgerRepository ledgerRepository;

    private DepositService depositService;

    @BeforeEach
    void setUp() {
        depositService = new DepositService(walletRepository, ledgerRepository);
    }

    @Nested
    @DisplayName("Cenários de Sucesso")
    class SuccessCases {

        @Test
        @DisplayName("Deve creditar valor e retornar saldo anterior e novo")
        void shouldCreditAmountAndReturnBalances() {
            // Given
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet();
            wallet.setId(UUID.randomUUID());
            wallet.setBalance(new BigDecimal("100.00"));
            when(walletRepository.findByUserIdWithLock(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));
            when(ledgerRepository.append(any())).thenAnswer(inv -> inv.getArgument(0));

            DepositCommand command = new DepositCommand(new BigDecimal("50.00"), "Depósito teste");

            // When
            WalletResponse response = depositService.execute(command, userId);

            // Then
            assertThat(response.previousBalance()).isEqualByComparingTo(new BigDecimal("100.00"));
            assertThat(response.balance()).isEqualByComparingTo(new BigDecimal("150.00"));
            assertThat(wallet.getBalance()).isEqualByComparingTo(new BigDecimal("150.00"));
            verify(walletRepository).save(wallet);
            verify(ledgerRepository).append(any());
        }

        @Test
        @DisplayName("Deve aceitar valor com centavos")
        void shouldAcceptAmountWithCents() {
            // Given
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet();
            wallet.setId(UUID.randomUUID());
            wallet.setBalance(BigDecimal.ZERO);
            when(walletRepository.findByUserIdWithLock(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(ledgerRepository.append(any())).thenAnswer(inv -> inv.getArgument(0));

            DepositCommand command = new DepositCommand(new BigDecimal("10.01"), "Depósito centavos");

            // When
            WalletResponse response = depositService.execute(command, userId);

            // Then
            assertThat(response.balance()).isEqualByComparingTo(new BigDecimal("10.01"));
            assertThat(wallet.getBalance()).isEqualByComparingTo(new BigDecimal("10.01"));
            verify(ledgerRepository).append(any());
        }
    }

    @Nested
    @DisplayName("Cenários de Erro")
    class ErrorCases {

        @Test
        @DisplayName("Deve lançar exceção quando valor é nulo")
        void shouldThrowWhenAmountIsNull() {
            // Given
            DepositCommand command = new DepositCommand(null, "Teste");

            // When & Then
            assertThatThrownBy(() -> depositService.execute(command, UUID.randomUUID()))
                    .isInstanceOf(InvalidAmountException.class);
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor é zero")
        void shouldThrowWhenAmountIsZero() {
            // Given
            DepositCommand command = new DepositCommand(BigDecimal.ZERO, "Teste");

            // When & Then
            assertThatThrownBy(() -> depositService.execute(command, UUID.randomUUID()))
                    .isInstanceOf(InvalidAmountException.class);
        }

        @Test
        @DisplayName("Deve lançar exceção quando valor é negativo")
        void shouldThrowWhenAmountIsNegative() {
            // Given
            DepositCommand command = new DepositCommand(new BigDecimal("-10.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> depositService.execute(command, UUID.randomUUID()))
                    .isInstanceOf(InvalidAmountException.class);
        }

        @Test
        @DisplayName("Deve lançar exceção quando wallet não existe")
        void shouldThrowWhenWalletNotFound() {
            // Given
            UUID userId = UUID.randomUUID();
            when(walletRepository.findByUserIdWithLock(userId)).thenReturn(Optional.empty());
            DepositCommand command = new DepositCommand(new BigDecimal("100.00"), "Teste");

            // When & Then
            assertThatThrownBy(() -> depositService.execute(command, userId))
                    .isInstanceOf(WalletNotFoundException.class);
        }
    }
}