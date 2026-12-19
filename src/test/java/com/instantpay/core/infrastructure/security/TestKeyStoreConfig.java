package com.instantpay.core.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Configuração de teste para KeyStorePort que gera chaves em memória.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Configuration
@Profile({"test", "unit-test"})
public class TestKeyStoreConfig {

    @Bean
    @Primary
    public KeyStorePort keyStorePort() {
        return new KeyStorePort() {
            private final KeyStorePort.PublicKeyEntry publicKeyEntry;
            private final KeyStorePort.PrivateKeyEntry privateKeyEntry;

            {
                try {
                    KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
                    keyGen.initialize(2048);
                    KeyPair keyPair = keyGen.generateKeyPair();
                    PrivateKey privateKey = keyPair.getPrivate();
                    PublicKey publicKey = keyPair.getPublic();
                    String kid = "test-kid-" + java.util.UUID.randomUUID().toString().substring(0, 8);
                    Instant now = Instant.now();
                    Instant notAfter = now.plusSeconds(86400); // 24 hours

                    this.privateKeyEntry = new KeyStorePort.PrivateKeyEntry(kid, privateKey, now, notAfter);
                    this.publicKeyEntry = new KeyStorePort.PublicKeyEntry(kid, publicKey, now, now.plusSeconds(86400));
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to generate test keys", e);
                }
            }

            @Override
            public PrivateKeyEntry getActivePrivateKey() {
                return privateKeyEntry;
            }

            @Override
            public Optional<PublicKeyEntry> getPublicKey(String kid) {
                return publicKeyEntry.kid().equals(kid) ? Optional.of(publicKeyEntry) : Optional.empty();
            }

            @Override
            public List<PublicKeyEntry> getActivePublicKeys() {
                return List.of(publicKeyEntry);
            }
        };
    }
}