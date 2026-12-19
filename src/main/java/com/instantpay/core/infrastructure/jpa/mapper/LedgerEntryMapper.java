package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.LedgerEntry;
import com.instantpay.core.infrastructure.jpa.entity.LedgerEntryEntity;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para conversão entre LedgerEntry (Domain) e LedgerEntryEntity (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring")
public interface LedgerEntryMapper {

    LedgerEntryMapper INSTANCE = Mappers.getMapper(LedgerEntryMapper.class);

    LedgerEntry toDomain(LedgerEntryEntity entity);

    LedgerEntryEntity toEntity(LedgerEntry domain);
}
