package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.User;
import com.instantpay.core.domain.model.UserType;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.infrastructure.jpa.entity.UserEntity;
import com.instantpay.core.infrastructure.jpa.entity.WalletEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para conversão entre User (Domain) e UserEntity (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring", uses = WalletMapper.class)
public interface UserMapper {

    UserMapper INSTANCE = Mappers.getMapper(UserMapper.class);

    @Mapping(target = "wallet", source = "wallet", qualifiedByName = "withUser")
    User toDomain(UserEntity entity);

    @Mapping(target = "wallet", source = "wallet", qualifiedByName = "withoutUser")
    UserEntity toEntity(User domain);
}