package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import com.instantpay.core.infrastructure.jpa.entity.WalletEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para conversão entre Wallet (Domain) e WalletEntity (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring")
public interface WalletMapper {

    WalletMapper INSTANCE = Mappers.getMapper(WalletMapper.class);

    @Mapping(target = "user", ignore = true)
    Wallet toDomain(WalletEntity entity);

    @Mapping(target = "user", ignore = true)
    WalletEntity toEntity(Wallet domain);

    @Named("withUser")
    @Mapping(target = "user", source = "user")
    Wallet toDomainWithUser(WalletEntity entity);

    @Named("withoutUser")
    @Mapping(target = "user", ignore = true)
    WalletEntity toEntityWithoutUser(Wallet domain);
}