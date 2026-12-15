package com.instantpay.core.domain.repository;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;

import java.util.Optional;
import java.util.UUID;

/**
 * Interface do repositório de Usuários (Porta de Saída - Domain).
 *
 * <p>Define o contrato para persistência de usuários. A implementação
 * concreta fica na camada de infrastructure (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface UserRepository {

    /**
     * Salva um novo usuário.
     */
    User save(User user);

    /**
     * Busca usuário por ID.
     */
    Optional<User> findById(UUID id);

    /**
     * Busca usuário por documento (CPF/CNPJ).
     */
    Optional<User> findByDocument(String document);

    /**
     * Busca usuário por e-mail.
     */
    Optional<User> findByEmail(String email);

    /**
     * Verifica se existe usuário com o documento.
     */
    boolean existsByDocument(String document);

    /**
     * Verifica se existe usuário com o e-mail.
     */
    boolean existsByEmail(String email);

    /**
     * Busca usuário por documento com lock pessimista (para transferências).
     */
    Optional<User> findByDocumentWithLock(String document);

    /**
     * Busca usuário por ID com lock pessimista.
     */
    Optional<User> findByIdWithLock(UUID id);

    /**
     * Busca usuários por tipo.
     */
    java.util.List<User> findByType(UserType type);
}