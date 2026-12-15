package com.instantpay.core.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Propriedades de configuração para transferências.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@ConfigurationProperties(prefix = "app.transfer")
public class TransferProperties {

    private BigDecimal maxAmount = new BigDecimal("100000.00");
    private BigDecimal minAmount = new BigDecimal("0.01");
    private boolean merchantCanSend = false;

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }

    public void setMaxAmount(BigDecimal maxAmount) {
        this.maxAmount = maxAmount;
    }

    public BigDecimal getMinAmount() {
        return minAmount;
    }

    public void setMinAmount(BigDecimal minAmount) {
        this.minAmount = minAmount;
    }

    public boolean isMerchantCanSend() {
        return merchantCanSend;
    }

    public void setMerchantCanSend(boolean merchantCanSend) {
        this.merchantCanSend = merchantCanSend;
    }
}