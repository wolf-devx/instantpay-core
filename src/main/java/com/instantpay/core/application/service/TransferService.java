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
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Implementação do caso de uso para transferência instantânea (estilo Pix).
 *
 * <p>Fluxo completo:
 * <ol>
 *   <li>Verifica idempotência (Redis) - retorna resposta anterior se já processada</li>
 *   <li>Valida perfil: MERCHANT não pode enviar transferências</li>
 *   <li>Busca pagador (usuário autenticado) e recebedor (por documento)</li>
 *   <li>Valida: não permitir auto-transferência, saldo suficiente</li>
 *   <li>Ordena carteiras por ID para evitar deadlocks em transferências cruzadas</li>
 *   <li>Aplica Pessimistic Locking (PESSIMISTIC_WRITE) nas duas carteiras</li>
 *   <li>Consulta Antifraude (WireMock) com Circuit Breaker + Retry</li>
 *   <li>Se aprovado: Débito + Crédito atômico em @Transactional</li>
 *   <li>Publica evento TransferCompletedEvent via @TransactionalEventListener (AFTER_COMMIT)</li>
 *   <li>Se negado/falha: Publica TransferFailedEvent</li>
 * </ol>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class TransferService implements TransferUseCase {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    // Eventos internos para TransactionalEventListener
    public record TransferCompletedInternalEvent(Transfer transfer, User payer, User payee) {}
    public record TransferFailedInternalEvent(Transfer transfer, User payer, User payee, String reason) {}

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final IdempotencyPort idempotencyPort;
    private final AntifraudClientPort antifraudClient;
    private final EventPublisherPort eventPublisher;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TransferProperties transferProperties;

    @Override
    @Transactional
    public TransferResponse execute(TransferCommand command, String idempotencyKey, UUID payerUserId) {
        log.info("Processing transfer - payer: {}, payeeDoc: {}, amount: {}, idempotencyKey: {}",
                payerUserId, command.payeeDocument(), command.amount(), idempotencyKey);

        // 1. Verificar idempotência
        TransferResponse cachedResponse = idempotencyPort.checkAndStore(idempotencyKey);
        if (cachedResponse != null) {
            log.info("Idempotency key already processed, returning cached response: {}", idempotencyKey);
            return cachedResponse;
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

        // 6. Validar valor
        BigDecimal amount = command.amount();
        if (amount == null || amount.signum() <= 0) {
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
            // Timeout - marcar transferência como falhada
            savedTransfer.markFailed("Timeout no serviço de antifraude: " + e.getMessage());
            transferRepository.save(savedTransfer);
            publishTransferFailedEvent(savedTransfer, payer, payee, "Timeout no antifraude");
            throw e;
        } catch (AntifraudUnavailableException e) {
            // Serviço indisponível - marcar transferência como falhada
            savedTransfer.markFailed("Serviço de antifraude indisponível: " + e.getMessage());
            transferRepository.save(savedTransfer);
            publishTransferFailedEvent(savedTransfer, payer, payee, "Antifraude indisponível");
            throw e;
        }

        // 11. Processar resposta do antifraude
        if (antifraudResponse.isDenied()) {
            log.warn("Transfer denied by antifraud: {} - reason: {} - riskScore: {}",
                    savedTransfer.getId(), antifraudResponse.reason(), antifraudResponse.riskScore());

            savedTransfer.markAuthorized(
                    antifraudResponse.transactionId().toString(),
                    antifraudResponse.reason(),
                    antifraudResponse.riskScore()
            );
            savedTransfer.markFailed("Negado pelo antifraude: " + antifraudResponse.reason());
            transferRepository.save(savedTransfer);

            publishTransferFailedEvent(savedTransfer, payer, payee,
                    "Negado pelo antifraude: " + antifraudResponse.reason());

            throw new AntifraudRejectedException(
                    antifraudResponse.transactionId().toString(),
                    antifraudResponse.reason(),
                    antifraudResponse.riskScore()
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

        // Marcar transferência como completada
        savedTransfer.markCompleted();
        Transfer completedTransfer = transferRepository.save(savedTransfer);

        log.info("Transfer completed: {} - payer: {} (new balance: {}) -> payee: {} (new balance: {})",
                completedTransfer.getId(),
                payerUserId, payerWallet.getBalance(),
                payee.getId(), payeeWallet.getBalance());

        // 13. Criar resposta
        TransferResponse response = mapToResponse(completedTransfer, payerWallet, payeeWallet,
                payerPreviousBalance, payeePreviousBalance);

        // 14. Publicar evento interno para TransactionalEventListener (AFTER_COMMIT)
        applicationEventPublisher.publishEvent(new TransferCompletedInternalEvent(completedTransfer, payer, payee));

        // 15. Armazenar resposta no cache de idempotência
        idempotencyPort.storeResponse(idempotencyKey, response);

        return response;
    }

    /**
     * Evento publicado APÓS commit da transação para garantir consistência.
     * O RabbitMQ receberá o evento apenas se a transação for commitada com sucesso.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleTransferCompletedInternalEvent(TransferCompletedInternalEvent internalEvent) {
        Transfer transfer = internalEvent.transfer();
        User payer = internalEvent.payer();
        User payee = internalEvent.payee();

        String correlationId = UUID.randomUUID().toString();
        TransferCompletedEvent event = new TransferCompletedEvent(
                transfer.getId(),
                transfer.getPayerWallet().getId(),
                transfer.getPayeeWallet().getId(),
                transfer.getAmount(),
                transfer.getDescription(),
                payer.getDocument(),
                payee.getDocument(),
                transfer.getCompletedAt(),
                correlationId
        );
        eventPublisher.publishTransferCompleted(event);
        log.debug("TransferCompletedEvent published for transfer: {}", transfer.getId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleTransferFailedInternalEvent(TransferFailedInternalEvent internalEvent) {
        Transfer transfer = internalEvent.transfer();
        User payer = internalEvent.payer();
        User payee = internalEvent.payee();
        String reason = internalEvent.reason();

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
                transfer.getCompletedAt(),
                correlationId
        );
        eventPublisher.publishTransferFailed(event);
        log.debug("TransferFailedEvent published for transfer: {}", transfer.getId());
    }

    private void publishTransferFailedEvent(Transfer transfer, User payer, User payee, String reason) {
        // Publicar evento interno para TransactionalEventListener (AFTER_COMMIT)
        applicationEventPublisher.publishEvent(new TransferFailedInternalEvent(transfer, payer, payee, reason));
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