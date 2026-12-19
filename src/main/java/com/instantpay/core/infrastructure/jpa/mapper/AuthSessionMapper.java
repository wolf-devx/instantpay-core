package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.AuthSession;
import com.instantpay.core.infrastructure.jpa.entity.AuthSessionEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para AuthSession.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring", uses = {UserMapper.class})
public interface AuthSessionMapper {

    AuthSessionMapper INSTANCE = Mappers.getMapper(AuthSessionMapper.class);

    @Mapping(target = "user", source = "user")
    AuthSession toDomain(AuthSessionEntity entity);

    @Mapping(target = "user", source = "user")
    AuthSessionEntity toEntity(AuthSession domain);
}