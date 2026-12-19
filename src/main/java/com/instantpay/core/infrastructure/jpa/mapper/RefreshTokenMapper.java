package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.RefreshToken;
import com.instantpay.core.infrastructure.jpa.entity.RefreshTokenEntity;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para RefreshToken.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring", uses = {AuthSessionMapper.class})
public interface RefreshTokenMapper {

    RefreshTokenMapper INSTANCE = Mappers.getMapper(RefreshTokenMapper.class);

    RefreshToken toDomain(RefreshTokenEntity entity);

    RefreshTokenEntity toEntity(RefreshToken domain);
}