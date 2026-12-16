package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.WalletResponse;
import com.instantpay.core.domain.exception.WalletNotFoundException;
import com.instantpay.core.domain.model.Wallet;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Testes unitários para GetWalletService.
 *
 * Cobre: consulta de saldo, carteira inexistente e ausência de escrita (somente leitura).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GetWalletService - Testes Unitários")
class GetWalletServiceTest {

    @Mock
    private WalletRepository walletRepository;

    private GetWalletService getWalletService;

    @BeforeEach
    void setUp() {
        getWalletService = new GetWalletService(walletRepository);
    }

    @Nested
    @DisplayName("Cenários de Sucesso")
    class SuccessCases {

        @Test
        @DisplayName("Deve retornar a carteira com o saldo atual")
        void shouldReturnWalletWithCurrentBalance() {
            // Given
            UUID userId = UUID.randomUUID();
            UUID walletId = UUID.randomUUID();
            Wallet wallet = new Wallet();
            wallet.setId(walletId);
            wallet.setBalance(new BigDecimal("250.75"));
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.of(wallet));

            // When
            WalletResponse response = getWalletService.execute(userId);

            // Then
            assertThat(response.walletId()).isEqualTo(walletId);
            assertThat(response.balance()).isEqualByComparingTo(new BigDecimal("250.75"));
            assertThat(response.previousBalance()).isNull();
        }

        @Test
        @DisplayName("Deve retornar carteira recém-criada com saldo zero")
        void shouldReturnNewWalletWithZeroBalance() {
            // Given
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet();
            wallet.setId(UUID.randomUUID());
            wallet.setBalance(BigDecimal.ZERO);
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.of(wallet));

            // When
            WalletResponse response = getWalletService.execute(userId);

            // Then
            assertThat(response.balance()).isEqualByComparingTo(BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("Cenários de Erro")
    class ErrorCases {

        @Test
        @DisplayName("Deve lançar exceção quando wallet não existe")
        void shouldThrowWhenWalletNotFound() {
            // Given
            UUID userId = UUID.randomUUID();
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.empty());

            // When & Then
            assertThatThrownBy(() -> getWalletService.execute(userId))
                    .isInstanceOf(WalletNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Operação somente leitura")
    class ReadOnlyBehaviour {

        @Test
        @DisplayName("Não deve salvar a carteira ao consultá-la")
        void shouldNotSaveWalletOnQuery() {
            // Given
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet();
            wallet.setId(UUID.randomUUID());
            wallet.setBalance(new BigDecimal("10.00"));
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.of(wallet));

            // When
            getWalletService.execute(userId);

            // Then
            verify(walletRepository).findByUserId(userId);
            verifyNoMoreInteractions(walletRepository);
        }
    }
}
