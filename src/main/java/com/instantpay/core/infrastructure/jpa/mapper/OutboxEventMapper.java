package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.OutboxEvent;
import com.instantpay.core.infrastructure.jpa.entity.OutboxEventEntity;
import org.mapstruct.Mapper;

/**
 * Mapper para conversão entre OutboxEvent (Domain) e OutboxEventEntity (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring")
public interface OutboxEventMapper {

    OutboxEvent toDomain(OutboxEventEntity entity);

    OutboxEventEntity toEntity(OutboxEvent domain);
}
