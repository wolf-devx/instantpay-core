package com.instantpay.core.infrastructure.jpa.entity;

import com.instantpay.core.domain.model.LedgerEntryType;
import com.instantpay.core.domain.model.LedgerOriginType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Entidade JPA do ledger de partidas dobradas (tabela ledger_entries).
 *
 * <p>Registro append-only: não há operações de atualização ou remoção. O
 * {@code balance_after} é congelado no momento do lançamento para permitir
 * auditoria e extrato sem recalcular a carteira.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Entity
@Table(name = "ledger_entries",
       indexes = {
           @Index(name = "idx_ledger_entries_wallet_created", columnList = "wallet_id, created_at"),
           @Index(name = "idx_ledger_entries_origin", columnList = "origin_type, origin_id")
       })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class LedgerEntryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "wallet_id", nullable = false)
    private UUID walletId;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin_type", nullable = false, length = 30)
    private LedgerOriginType originType;

    @Column(name = "origin_id", nullable = false)
    private UUID originId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 20)
    private LedgerEntryType entryType;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "description", length = 500)
    private String description;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
