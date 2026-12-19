package com.instantpay.core.application.service;

import com.instantpay.core.application.dto.UserResponse;
import com.instantpay.core.application.port.in.CreateUserCommand;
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
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Implementação do caso de uso para criação de usuário.
 *
 * <p>Regras de negócio:
 * <ul>
 *   <li>CPF/CNPJ e E-mail devem ser únicos</li>
 *   <li>Senha hasheada com BCrypt</li>
 *   <li>Carteira (Wallet) criada automaticamente com saldo zero</li>
 *   <li>Evento UserCreatedEvent enfileirado na outbox transacional</li>
 * </ul>
 *
 * <p>O evento é gravado na outbox dentro da mesma transação do cadastro e
 * publicado no RabbitMQ depois do commit, pelo poller da outbox. Assim não há
 * "evento fantasma" em rollback nem perda de evento quando o broker está fora.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class CreateUserService implements CreateUserUseCase {

    private static final Logger log = LoggerFactory.getLogger(CreateUserService.class);

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final OutboxPort outboxPort;

    @Override
    @Transactional
    public UserResponse execute(CreateUserCommand command) {
        String document = command.document();
        String email = command.email().toLowerCase();
        UserType userType = command.userType();

        log.info("Creating user: document={}, email={}, type={}", document, email, userType);

        // Validar unicidade de documento
        if (userRepository.existsByDocument(document)) {
            log.warn("Document already exists: {}", document);
            throw new UserAlreadyExistsException("documento", document);
        }

        // Validar unicidade de e-mail
        if (userRepository.existsByEmail(email)) {
            log.warn("Email already exists: {}", email);
            throw new UserAlreadyExistsException("e-mail", email);
        }

        // Validar formato do documento
        validateDocument(document, userType);

        // Hash da senha
        String passwordHash = passwordEncoder.encode(command.password());

        // Criar usuário
        User user = switch (userType) {
            case COMMON -> User.createCommonUser(document, email, command.fullName(), passwordHash);
            case MERCHANT -> User.createMerchantUser(document, email, command.fullName(), passwordHash);
        };

        User savedUser = userRepository.save(user);
        log.debug("User saved with ID: {}", savedUser.getId());

        // Criar carteira automaticamente
        Wallet wallet = Wallet.createForUser(savedUser);
        Wallet savedWallet = walletRepository.save(wallet);
        log.debug("Wallet created for user: {} with ID: {}", savedUser.getId(), savedWallet.getId());

        // Enfileirar o evento na outbox (mesma transação do cadastro);
        // a publicação no broker ocorre após o commit, pelo poller da outbox.
        String correlationId = UUID.randomUUID().toString();
        UserCreatedEvent event = new UserCreatedEvent(
                savedUser.getId(),
                savedUser.getDocument(),
                savedUser.getEmail(),
                savedUser.getFullName(),
                savedUser.getType(),
                savedWallet.getId(),
                correlationId
        );
        outboxPort.enqueue(event, OutboxPort.Destination.USER_CREATED);
        log.debug("UserCreatedEvent queued in outbox for user: {}", savedUser.getId());

        return mapToResponse(savedUser, savedWallet);
    }

    private void validateDocument(String document, UserType userType) {
        if (userType == UserType.COMMON && document.length() != 11) {
            throw new InvalidDocumentException(document, "CPF deve ter 11 dígitos");
        }
        if (userType == UserType.MERCHANT && document.length() != 14) {
            throw new InvalidDocumentException(document, "CNPJ deve ter 14 dígitos");
        }

        // Validação básica de dígitos
        if (!document.matches("\\d+")) {
            throw new InvalidDocumentException(document, "Documento deve conter apenas números");
        }

        // Verificar sequências inválidas (ex: 11111111111)
        if (document.chars().distinct().count() == 1) {
            throw new InvalidDocumentException(document, "Documento não pode ser sequência de dígitos iguais");
        }
    }

    private UserResponse mapToResponse(User user, Wallet wallet) {
        return new UserResponse(
                user.getId(),
                user.getDocument(),
                user.getEmail(),
                user.getFullName(),
                user.getType(),
                user.getActive(),
                new UserResponse.WalletInfo(wallet.getId(), wallet.getBalance()),
                user.getCreatedAt()
        );
    }
}
