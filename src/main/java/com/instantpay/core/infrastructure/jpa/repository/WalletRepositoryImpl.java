package com.instantpay.core.infrastructure.jpa.repository;

import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.domain.repository.WalletRepository;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import com.instantpay.core.infrastructure.jpa.entity.WalletEntity;
import com.instantpay.core.infrastructure.jpa.mapper.WalletMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Implementação do WalletRepository usando Spring Data JPA.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Repository
@RequiredArgsConstructor
public class WalletRepositoryImpl implements WalletRepository {

    private final WalletJpaRepository jpaRepository;
    private final UserJpaRepository userJpaRepository;
    private final WalletMapper mapper;

    @Override
    public Wallet save(Wallet wallet) {
        WalletEntity entity = mapper.toEntity(wallet);
        resolveUserReference(entity, wallet);
        WalletEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    /**
     * Resolve a referência do usuário responsável pela FK {@code user_id} (NOT NULL).
     *
     * <p>O mapper ignora a relação {@code UserEntity <-> WalletEntity} para evitar
     * recursão infinita entre os dois tipos. Sem essa resolução explícita, a coluna
     * {@code user_id} seria gravada como {@code null} em atualizações, violando a
     * constraint {@code wallets_user_id_not_null}.
     */
    private void resolveUserReference(WalletEntity entity, Wallet wallet) {
        // Criação: o domínio já carrega o usuário (Wallet.createForUser).
        if (wallet.getUser() != null && wallet.getUser().getId() != null) {
            UserEntity userEntity = userJpaRepository.findById(wallet.getUser().getId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Usuário não encontrado para a carteira: " + wallet.getUser().getId()));
            entity.setUser(userEntity);
            return;
        }

        // Atualização: reutiliza o usuário já vinculado à carteira existente.
        if (entity.getId() != null) {
            jpaRepository.findById(entity.getId())
                    .ifPresent(existing -> entity.setUser(existing.getUser()));
        }
    }

    @Override
    public Optional<Wallet> findById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Wallet> findByUserId(UUID userId) {
        return jpaRepository.findByUserId(userId).map(mapper::toDomain);
    }

    /**
     * Busca a carteira do usuário já bloqueada para escrita.
     *
     * <p>O lock é obtido pelo ID da carteira (não por join com {@code users}),
     * de modo que apenas a linha de {@code wallets} seja bloqueada. Isso
     * mantém a mesma ordem de aquisição de locks do fluxo de transferência
     * (usuários primeiro, carteiras depois) e evita deadlock entre depósito
     * e transferência concorrentes.
     */
    @Override
    public Optional<Wallet> findByUserIdWithLock(UUID userId) {
        return jpaRepository.findByUserId(userId)
                .flatMap(wallet -> jpaRepository.findByIdWithLock(wallet.getId())
                        .map(mapper::toDomain));
    }

    @Override
    public Optional<Wallet> findByIdWithLock(UUID id) {
        return jpaRepository.findByIdWithLock(id).map(mapper::toDomain);
    }
}