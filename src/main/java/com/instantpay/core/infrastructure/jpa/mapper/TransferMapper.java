package com.instantpay.core.infrastructure.jpa.mapper;

import com.instantpay.core.domain.model.Transfer;
import com.instantpay.core.domain.model.TransferStatus;
import com.instantpay.core.domain.model.Wallet;
import com.instantpay.core.infrastructure.jpa.entity.TransferEntity;
import com.instantpay.core.infrastructure.jpa.entity.WalletEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Mapper para conversão entre Transfer (Domain) e TransferEntity (JPA).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Mapper(componentModel = "spring", uses = WalletMapper.class)
public interface TransferMapper {

    TransferMapper INSTANCE = Mappers.getMapper(TransferMapper.class);

    @Mapping(target = "payerWallet", source = "payerWallet", qualifiedByName = "withUser")
    @Mapping(target = "payeeWallet", source = "payeeWallet", qualifiedByName = "withUser")
    Transfer toDomain(TransferEntity entity);

    @Mapping(target = "payerWallet", source = "payerWallet", qualifiedByName = "withoutUser")
    @Mapping(target = "payeeWallet", source = "payeeWallet", qualifiedByName = "withoutUser")
    TransferEntity toEntity(Transfer domain);

    @Mapping(target = "payerWallet", ignore = true)
    @Mapping(target = "payeeWallet", ignore = true)
    Transfer toDomainWithoutWallets(TransferEntity entity);

    @Mapping(target = "payerWallet", ignore = true)
    @Mapping(target = "payeeWallet", ignore = true)
    TransferEntity toEntityWithoutWallets(Transfer domain);
}