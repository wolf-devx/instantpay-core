package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.AntifraudRequest;
import com.instantpay.core.application.dto.AntifraudResponse;
import com.instantpay.core.application.dto.IdempotencyKey;
import com.instantpay.core.application.dto.TransferCommand;
import com.instantpay.core.application.dto.TransferResponse;
import com.instantpay.core.application.port.in.TransferUseCase;
import com.instantpay.core.application.port.out.AntifraudClientPort;
import com.instantpay.core.application.port.out.IdempotencyPort;
import com.instantpay.core.application.port.out.OutboxPort;
import com.instantpay.core.domain.event.TransferCompletedEvent;
import com.instantpay.core.domain.event.TransferFailedEvent;
import com.instantpay.core.domain.exception.*;
import com.instantpay.core.domain.model.LedgerEntry;
import com.instantpay.core.domain.model.LedgerOriginType;
import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.LedgerRepository;
import com.instantpay.core.domain.repository.TransferRepository;
import com.instantpay.core.domain.repository.UserRepository;
import com.instantpay.core.domain.repository.WalletRepository;
import com.instantpay.core.domain.valueobject.Money;
import com.instantpay.core.infrastructure.config.TransferProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação do caso de uso para transferência instantânea (estilo Pix).
 *
 * <p>Fluxo completo:
 * <ol>
 *   <li>Reserva atomicamente a idempotência (Redis SET NX) - retorna resposta/erro anterior se já processada</li>
 *   <li>Valida perfil: MERCHANT não pode enviar transferências</li>
 *   <li>Busca pagador (usuário autenticado) e recebedor (por documento)</li>
 *   <li>Valida: não permitir auto-transferência, saldo suficiente</li>
 *   <li>Ordena carteiras por ID para evitar deadlocks em transferências cruzadas</li>
 *   <li>Aplica Pessimistic Locking (PESSIMISTIC_WRITE) nas duas carteiras</li>
 *   <li>Consulta Antifraude (WireMock) com Circuit Breaker + Retry</li>
 *   <li>Se aprovado: Débito + Crédito atômico em @Transactional</li>
 *   <li>Grava o evento na outbox transacional (publicado após o commit)</li>
 *   <li>Se negado/falha: persiste FAILED (commit via noRollbackFor) e enfileira o evento de falha</li>
 * </ol>
 *
 * <p><strong>Publicação de eventos:</strong> os eventos são gravados na outbox
 * transacional dentro da transação de negócio. O poller publica no broker apenas
 * eventos já commitados, portanto nunca há publicação dentro da transação nem
 * perda de evento quando o broker está indisponível.
 *
 * <p><strong>Trade-off conhecido:</strong> a consulta ao antifraude (HTTP) ocorre
 * depois da aquisição dos locks pessimistas das carteiras, mantendo o lock durante
 * a chamada externa. Isso reduz o throughput de transferências concorrentes, mas
 * foi mantido deliberadamente: mover a chamada para antes do lock exporia uma
 * janela TOCTOU entre a autorização e o débito.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class TransferService implements TransferUseCase {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    /**
     * Holder do desfecho de idempotência para persistir somente após o commit
     * (ou liberar a reserva em rollback).
     */
    private static final class IdempotencyOutcome {
        private TransferResponse response;
        private IdempotencyPort.Failure failure;
    }

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerRepository ledgerRepository;
    private final IdempotencyPort idempotencyPort;
    private final AntifraudClientPort antifraudClient;
    private final OutboxPort outboxPort;
    private final TransferProperties transferProperties;

    @Override
    @Transactional(noRollbackFor = {
            AntifraudRejectedException.class,
            AntifraudTimeoutException.class,
            AntifraudUnavailableException.class
    })
    public TransferResponse execute(TransferCommand command, String idempotencyKey, UUID payerUserId) {
        log.info("Processing transfer - payer: {}, payeeDoc: {}, amount: {}, idempotencyKey: {}",
                payerUserId, command.payeeDocument(), command.amount(), idempotencyKey);

        IdempotencyOutcome outcome = new IdempotencyOutcome();

        // Chave com escopo do pagador: o namespace de idempotência é sempre
        // (dono, chave). Sem esse escopo, a chave de um cliente poderia
        // revelar o desfecho de uma operação de outro cliente.
        IdempotencyKey scopedKey = new IdempotencyKey(payerUserId, idempotencyKey);

        // 1. Reserva atômica de idempotência (Redis SET NX)
        IdempotencyPort.ReservationResult reservation = idempotencyPort.tryReserve(scopedKey);

        if (reservation instanceof IdempotencyPort.CachedSuccess cachedSuccess) {
            log.info("Idempotency key already completed, returning cached response for payer: {}", payerUserId);
            return cachedSuccess.response();
        }
        if (reservation instanceof IdempotencyPort.CachedFailure cachedFailure) {
            log.info("Idempotency key already failed, replaying stored failure for payer: {}", payerUserId);
            throw toDomainException(cachedFailure.failure());
        }
        if (reservation instanceof IdempotencyPort.InProgress) {
            log.warn("Idempotency key is still being processed by another request for payer: {}", payerUserId);
            throw new IdempotencyConflictException(
                    "Requisição com a mesma Idempotency-Key ainda está em processamento");
        }
        if (!(reservation instanceof IdempotencyPort.Acquired acquired)) {
            throw new IllegalStateException("Resultado de idempotência desconhecido: " + reservation);
        }

        String reservationToken = acquired.token();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    persistOutcome(scopedKey, reservationToken, outcome);
                }

                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        releaseReservation(scopedKey, reservationToken);
                    }
                }
            });

            return doExecute(command, idempotencyKey, payerUserId, outcome);
        }

        // Sem transação ativa (ex.: teste unitário sem proxy Spring): emula commit/rollback
        try {
            TransferResponse response = doExecute(command, idempotencyKey, payerUserId, outcome);
            persistOutcome(scopedKey, reservationToken, outcome);
            return response;
        } catch (RuntimeException | Error e) {
            if (outcome.failure != null) {
                // Em produção as exceções de antifraude estão em noRollbackFor -> commit
                persistOutcome(scopedKey, reservationToken, outcome);
            } else {
                releaseReservation(scopedKey, reservationToken);
            }
            throw e;
        }
    }

    private TransferResponse doExecute(TransferCommand command, String idempotencyKey,
                                       UUID payerUserId, IdempotencyOutcome outcome) {
        // Fallback de segurança: se o cache expirou (ou Redis foi limpo), recupera do banco.
        // A consulta é escopada pelo pagador: uma chave de idempotência pertence
        // a quem a criou, nunca a outro cliente.
        Optional<Transfer> existingTransfer =
                transferRepository.findByIdempotencyKey(payerUserId, idempotencyKey);
        if (existingTransfer.isPresent()) {
            return handleExistingTransfer(existingTransfer.get(), idempotencyKey, outcome);
        }

        // 2. Buscar pagador (usuário autenticado)
        User payer = userRepository.findByIdWithLock(payerUserId)
                .orElseThrow(() -> new WalletNotFoundException("Usuário pagador não encontrado: " + payerUserId));

        // 3. Validar perfil: MERCHANT não pode enviar
        if (payer.getType() == UserType.MERCHANT) {
            log.warn("MERCHANT user attempted to send transfer: {}", payerUserId);
            throw new MerchantCannotSendException();
        }

        if (!payer.getActive()) {
            throw new UserInactiveException();
        }

        // 4. Buscar recebedor por documento
        User payee = userRepository.findByDocument(command.payeeDocument())
                .orElseThrow(() -> new PayeeNotFoundException(command.payeeDocument()));

        if (!payee.getActive()) {
            throw new PayeeNotFoundException("Recebedor inativo: " + command.payeeDocument());
        }

        // 5. Validar: não permitir auto-transferência
        if (payer.getId().equals(payee.getId())) {
            log.warn("Self-transfer attempted by user: {}", payerUserId);
            throw new SelfTransferNotAllowedException();
        }

        // 6. Validar valor (normalizado para 2 casas decimais)
        BigDecimal amount = Money.normalize(command.amount(), "transferência");
        if (amount.signum() <= 0) {
            throw new InvalidAmountException(amount, "transferência");
        }
        if (amount.compareTo(transferProperties.getMinAmount()) < 0) {
            throw new InvalidAmountException("Valor inferior ao mínimo de R$ " + transferProperties.getMinAmount());
        }
        if (amount.compareTo(transferProperties.getMaxAmount()) > 0) {
            throw new InvalidAmountException("Valor excede limite máximo de R$ " + transferProperties.getMaxAmount());
        }

        // 7. Buscar carteiras com Pessimistic Locking ordenadas por ID (evita deadlock)
        UUID walletId1 = payer.getWallet().getId();
        UUID walletId2 = payee.getWallet().getId();

        // Ordenar por ID para garantir ordem consistente de locking
        UUID firstWalletId = walletId1.compareTo(walletId2) < 0 ? walletId1 : walletId2;
        UUID secondWalletId = walletId1.compareTo(walletId2) < 0 ? walletId2 : walletId1;

        Wallet firstWallet = walletRepository.findByIdWithLock(firstWalletId)
                .orElseThrow(() -> new WalletNotFoundException(firstWalletId));
        Wallet secondWallet = walletRepository.findByIdWithLock(secondWalletId)
                .orElseThrow(() -> new WalletNotFoundException(secondWalletId));

        // Mapear de volta para payer/payee wallet
        Wallet payerWallet = firstWallet.getId().equals(walletId1) ? firstWallet : secondWallet;
        Wallet payeeWallet = firstWallet.getId().equals(walletId2) ? firstWallet : secondWallet;

        // 8. Validar saldo do pagador
        if (!payerWallet.hasSufficientBalance(amount)) {
            log.warn("Insufficient balance for user: {} - balance: {} - requested: {}",
                    payerUserId, payerWallet.getBalance(), amount);
            throw new InsufficientBalanceException(payerWallet.getBalance(), amount);
        }

        // 9. Criar transferência com status PENDING
        Transfer transfer = Transfer.createPending(
                payerWallet, payeeWallet, amount, command.description(), idempotencyKey
        );
        Transfer savedTransfer = transferRepository.save(transfer);
        log.debug("Transfer created with ID: {}", savedTransfer.getId());

        // 10. Consultar Antifraude (WireMock) com Circuit Breaker + Retry
        AntifraudRequest antifraudRequest = new AntifraudRequest(
                savedTransfer.getId(),
                payer.getDocument(),
                payee.getDocument(),
                amount,
                command.description()
        );

        log.debug("Calling antifraud service for transfer: {}", savedTransfer.getId());
        AntifraudResponse antifraudResponse;
        try {
            antifraudResponse = antifraudClient.authorize(antifraudRequest);
        } catch (AntifraudTimeoutException e) {
            // Timeout - marcar transferência como falhada (commit via noRollbackFor).
            // A mensagem persistida é sanitizada: nunca contém payload bruto do
            // terceiro, apenas texto curto e controlável.
            savedTransfer.markFailed("ANTIFRAUD_TIMEOUT", "Timeout no serviço de antifraude");
            transferRepository.save(savedTransfer);
            outcome.failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_TIMEOUT", "Timeout no serviço de antifraude", null, null, null);
            enqueueTransferFailedEvent(savedTransfer, payer, payee, "Timeout no antifraude");
            throw e;
        } catch (AntifraudUnavailableException e) {
            // Serviço indisponível - marcar transferência como falhada (commit via noRollbackFor).
            // O detalhe técnico da falha fica apenas no log (nunca no banco nem na resposta).
            log.error("Antifraud unavailable for transfer {}: {}", savedTransfer.getId(), e.getMessage());
            savedTransfer.markFailed("ANTIFRAUD_UNAVAILABLE", "Serviço de antifraude indisponível");
            transferRepository.save(savedTransfer);
            outcome.failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_UNAVAILABLE", "Serviço de antifraude indisponível", null, null, null);
            enqueueTransferFailedEvent(savedTransfer, payer, payee, "Antifraude indisponível");
            throw e;
        }

        // 11. Processar resposta do antifraude
        if (antifraudResponse.isDenied()) {
            log.warn("Transfer denied by antifraud: {} - reason: {} - riskScore: {}",
                    savedTransfer.getId(), antifraudResponse.reason(), antifraudResponse.riskScore());

            int riskScore = antifraudResponse.riskScore() != null ? antifraudResponse.riskScore() : 0;
            String antifraudTransactionId = antifraudResponse.transactionId().toString();
            String failureReason = "Negado pelo antifraude: " + antifraudResponse.reason();

            savedTransfer.markAuthorized(
                    antifraudTransactionId,
                    antifraudResponse.reason(),
                    riskScore
            );
            savedTransfer.markFailed("ANTIFRAUD_REJECTED", failureReason);
            transferRepository.save(savedTransfer);

            String failureMessage = String.format(
                    "Transferência negada pelo antifraude. Motivo: %s, Risk Score: %d",
                    antifraudResponse.reason(), riskScore);
            outcome.failure = new IdempotencyPort.Failure(
                    "ANTIFRAUD_REJECTED", failureMessage, antifraudTransactionId,
                    antifraudResponse.reason(), riskScore);

            enqueueTransferFailedEvent(savedTransfer, payer, payee, failureReason);

            throw new AntifraudRejectedException(
                    antifraudTransactionId,
                    antifraudResponse.reason(),
                    riskScore
            );
        }

        // 12. Antifraude aprovou - processar débito/crédito
        log.debug("Antifraud approved transfer: {} - transactionId: {}",
                savedTransfer.getId(), antifraudResponse.transactionId());

        savedTransfer.markAuthorized(
                antifraudResponse.transactionId().toString(),
                antifraudResponse.reason(),
                antifraudResponse.riskScore()
        );

        // Débito no pagador
        BigDecimal payerPreviousBalance = payerWallet.getBalance();
        payerWallet.debit(amount);

        // Crédito no recebedor
        BigDecimal payeePreviousBalance = payeeWallet.getBalance();
        payeeWallet.credit(amount);

        // Salvar carteiras atualizadas
        walletRepository.save(payerWallet);
        walletRepository.save(payeeWallet);

        // Lançamentos no ledger (partidas dobradas): débito do pagador e crédito
        // do recebedor, gravados na mesma transação que altera o saldo.
        appendLedgerEntries(savedTransfer.getId(), payerWallet, payeeWallet, amount);

        // Marcar transferência como completada
        savedTransfer.markCompleted();
        // Persistir os saldos resultantes: permite reconstruir exatamente a mesma
        // resposta no fallback de banco (quando o cache de idempotência expirou).
        savedTransfer.setPayerBalanceAfter(payerWallet.getBalance());
        savedTransfer.setPayeeBalanceAfter(payeeWallet.getBalance());
        Transfer completedTransfer = transferRepository.save(savedTransfer);

        log.info("Transfer completed: {} - payer: {} (new balance: {}) -> payee: {} (new balance: {})",
                completedTransfer.getId(),
                payerUserId, payerWallet.getBalance(),
                payee.getId(), payeeWallet.getBalance());

        // 13. Criar resposta
        TransferResponse response = mapToResponse(completedTransfer, payerWallet, payeeWallet,
                payerPreviousBalance, payeePreviousBalance);
        outcome.response = response;

        // 14. Gravar o evento na outbox (publicado no broker após o commit)
        enqueueTransferCompletedEvent(completedTransfer, payer, payee);

        return response;
    }

    private TransferResponse handleExistingTransfer(Transfer existing, String idempotencyKey,
                                                     IdempotencyOutcome outcome) {
        if (existing.getStatus() == TransferStatus.COMPLETED) {
            TransferResponse response = rebuildCompletedResponse(existing);
            outcome.response = response;
            log.info("Recovered completed transfer {} from database for idempotency key: {}",
                    existing.getId(), idempotencyKey);
            return response;
        }
        if (existing.getStatus() == TransferStatus.FAILED) {
            IdempotencyPort.Failure failure = failureFromTransfer(existing);
            outcome.failure = failure;
            log.info("Recovered failed transfer {} from database for idempotency key: {}",
                    existing.getId(), idempotencyKey);
            throw toDomainException(failure);
        }
        throw new IdempotencyConflictException(
                "Transferência com a mesma Idempotency-Key está em processamento: " + idempotencyKey);
    }

    private TransferResponse rebuildCompletedResponse(Transfer transfer) {
        UUID payerWalletId = transfer.getPayerWallet().getId();
        UUID payeeWalletId = transfer.getPayeeWallet().getId();

        // Usa os saldos persistidos na própria transferência (resposta original);
        // para transferências antigas sem esses campos, recorre ao saldo atual.
        BigDecimal payerBalance = transfer.getPayerBalanceAfter() != null
                ? transfer.getPayerBalanceAfter()
                : walletRepository.findById(payerWalletId).map(Wallet::getBalance).orElse(null);
        BigDecimal payeeBalance = transfer.getPayeeBalanceAfter() != null
                ? transfer.getPayeeBalanceAfter()
                : walletRepository.findById(payeeWalletId).map(Wallet::getBalance).orElse(null);

        return new TransferResponse(
                transfer.getId(),
                payerWalletId,
                payeeWalletId,
                transfer.getAmount(),
                transfer.getDescription(),
                transfer.getStatus(),
                transfer.getAntifraudTransactionId(),
                transfer.getAntifraudReason(),
                transfer.getAntifraudRiskScore(),
                payerBalance,
                payeeBalance,
                transfer.getCreatedAt(),
                transfer.getCompletedAt()
        );
    }

    /**
     * Reconstrói o desfecho de uma transferência falhada.
     *
     * <p>Usa o código estruturado ({@code failure_code}) quando disponível.
     * Para registros legados (sem o código), mantém a heurística textual como
     * fallback, sem alterar o comportamento já observado.
     */
    private IdempotencyPort.Failure failureFromTransfer(Transfer transfer) {
        String failureReason = transfer.getFailureReason();
        String failureCode = transfer.getFailureCode();

        if (failureCode != null) {
            return switch (failureCode) {
                case "ANTIFRAUD_REJECTED" -> {
                    int riskScore = transfer.getAntifraudRiskScore() != null
                            ? transfer.getAntifraudRiskScore() : 0;
                    String message = String.format(
                            "Transferência negada pelo antifraude. Motivo: %s, Risk Score: %d",
                            transfer.getAntifraudReason(), riskScore);
                    yield new IdempotencyPort.Failure(
                            "ANTIFRAUD_REJECTED", message,
                            transfer.getAntifraudTransactionId(), transfer.getAntifraudReason(), riskScore);
                }
                case "ANTIFRAUD_TIMEOUT" -> new IdempotencyPort.Failure(
                        "ANTIFRAUD_TIMEOUT", failureReason != null
                        ? failureReason : "Timeout no serviço de antifraude", null, null, null);
                default -> new IdempotencyPort.Failure(
                        "ANTIFRAUD_UNAVAILABLE", failureReason != null
                        ? failureReason : "Serviço de antifraude indisponível", null, null, null);
            };
        }

        // Fallback para registros gravados antes da existência do failure_code.
        if (transfer.getAntifraudReason() != null && failureReason != null
                && failureReason.startsWith("Negado pelo antifraude")) {
            int riskScore = transfer.getAntifraudRiskScore() != null
                    ? transfer.getAntifraudRiskScore() : 0;
            String message = String.format(
                    "Transferência negada pelo antifraude. Motivo: %s, Risk Score: %d",
                    transfer.getAntifraudReason(), riskScore);
            return new IdempotencyPort.Failure(
                    "ANTIFRAUD_REJECTED", message,
                    transfer.getAntifraudTransactionId(), transfer.getAntifraudReason(), riskScore);
        }
        if (failureReason != null && failureReason.contains("Timeout")) {
            return new IdempotencyPort.Failure("ANTIFRAUD_TIMEOUT", failureReason, null, null, null);
        }
        return new IdempotencyPort.Failure(
                "ANTIFRAUD_UNAVAILABLE",
                failureReason != null ? failureReason : "Serviço de antifraude indisponível",
                null, null, null);
    }

    /**
     * Grava os lançamentos de ledger da transferência (partidas dobradas).
     *
     * <p>O débito e o crédito são gravados na mesma transação que atualiza os
     * saldos das carteiras, garantindo que o ledger e o saldo nunca divirjam.
     */
    private void appendLedgerEntries(UUID transferId, Wallet payerWallet, Wallet payeeWallet,
                                     BigDecimal amount) {
        String description = "Transferência " + transferId;

        ledgerRepository.append(LedgerEntry.debit(
                payerWallet.getId(), LedgerOriginType.TRANSFER, transferId,
                amount, payerWallet.getBalance(), description));

        ledgerRepository.append(LedgerEntry.credit(
                payeeWallet.getId(), LedgerOriginType.TRANSFER, transferId,
                amount, payeeWallet.getBalance(), description));
    }

    private DomainException toDomainException(IdempotencyPort.Failure failure) {
        return switch (failure.errorCode()) {
            case "ANTIFRAUD_REJECTED" -> new AntifraudRejectedException(
                    failure.antifraudTransactionId(), failure.reason(), failure.riskScore());
            case "ANTIFRAUD_TIMEOUT" -> new AntifraudTimeoutException(failure.message());
            case "ANTIFRAUD_UNAVAILABLE" -> AntifraudUnavailableException.fromFormattedMessage(failure.message());
            default -> new IdempotencyConflictException(
                    "Falha de idempotência desconhecida: " + failure.errorCode());
        };
    }

    private void persistOutcome(IdempotencyKey key, String token, IdempotencyOutcome outcome) {
        try {
            if (outcome.response != null) {
                idempotencyPort.storeResponse(key, token, outcome.response);
            } else if (outcome.failure != null) {
                idempotencyPort.storeFailure(key, token, outcome.failure);
            } else {
                idempotencyPort.release(key, token);
            }
        } catch (Exception e) {
            log.error("Failed to persist idempotency outcome after commit for owner: {}", key.ownerId(), e);
        }
    }

    private void releaseReservation(IdempotencyKey key, String token) {
        try {
            idempotencyPort.release(key, token);
        } catch (Exception e) {
            log.warn("Failed to release idempotency reservation for owner: {}", key.ownerId(), e);
        }
    }

    /**
     * Grava o evento de conclusão na outbox transacional.
     *
     * <p>O evento é commitado junto com a transferência; a publicação no broker
     * acontece depois, pelo poller da outbox (nunca dentro da transação).
     */
    private void enqueueTransferCompletedEvent(Transfer transfer, User payer, User payee) {
        String correlationId = UUID.randomUUID().toString();
        TransferCompletedEvent event = new TransferCompletedEvent(
                transfer.getId(),
                transfer.getPayerWallet().getId(),
                transfer.getPayeeWallet().getId(),
                transfer.getAmount(),
                transfer.getDescription(),
                payer.getDocument(),
                payee.getDocument(),
                payer.getEmail(),
                payee.getEmail(),
                transfer.getCompletedAt(),
                correlationId
        );
        outboxPort.enqueue(event, OutboxPort.Destination.TRANSFER_COMPLETED);
    }

    /**
     * Grava o evento de falha na outbox transacional.
     */
    private void enqueueTransferFailedEvent(Transfer transfer, User payer, User payee, String reason) {
        String correlationId = UUID.randomUUID().toString();
        TransferFailedEvent event = new TransferFailedEvent(
                transfer.getId(),
                transfer.getPayerWallet().getId(),
                transfer.getPayeeWallet().getId(),
                transfer.getAmount(),
                transfer.getDescription(),
                reason,
                payer.getDocument(),
                payee.getDocument(),
                payer.getEmail(),
                payee.getEmail(),
                transfer.getCompletedAt(),
                correlationId
        );
        outboxPort.enqueue(event, OutboxPort.Destination.TRANSFER_FAILED);
    }

    private TransferResponse mapToResponse(Transfer transfer, Wallet payerWallet, Wallet payeeWallet,
                                            BigDecimal payerPreviousBalance, BigDecimal payeePreviousBalance) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getPayerWallet().getId(),
                transfer.getPayeeWallet().getId(),
                transfer.getAmount(),
                transfer.getDescription(),
                transfer.getStatus(),
                transfer.getAntifraudTransactionId(),
                transfer.getAntifraudReason(),
                transfer.getAntifraudRiskScore(),
                payerWallet.getBalance(),
                payeeWallet.getBalance(),
                transfer.getCreatedAt(),
                transfer.getCompletedAt()
        );
    }
}
