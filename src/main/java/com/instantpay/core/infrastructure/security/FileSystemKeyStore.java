package com.instantpay.core.infrastructure.security;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.io.Decoders;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementação de {@link KeyStorePort} baseada em sistema de arquivos.
 *
 * <p>Carrega chaves de arquivos PEM. Nos perfis de desenvolvimento/teste
 * ({@code local}/{@code test}), as chaves ausentes são geradas automaticamente
 * pelo {@link AutoKeyGenerator} antes do carregamento.
 *
 * <p>No perfil {@code docker}/produção, as chaves devem estar previamente
 * montadas (Docker Secrets, Kubernetes Secret, Vault, KMS/HSM) e validadas pelo
 * {@code docker-entrypoint.sh} — esta classe apenas as carrega, sem gerá-las.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@Profile({"local", "test", "docker"})
@RequiredArgsConstructor
public class FileSystemKeyStore implements KeyStorePort {

    private static final Logger log = LoggerFactory.getLogger(FileSystemKeyStore.class);

    private final JwtProperties properties;
    private final ObjectProvider<AutoKeyGenerator> autoKeyGenerator;

    private volatile PrivateKeyEntry activePrivateKey;
    private volatile List<PublicKeyEntry> activePublicKeys;

    @PostConstruct
    public void init() {
        loadKeys();
    }

    private synchronized void loadKeys() {
        try {
            Path privateKeyPath = properties.getPrivateKeyPath();
            Path publicKeyPath = properties.getPublicKeyPath();
            File privateKeyFile = privateKeyPath.toAbsolutePath().toFile();
            File publicKeyFile = publicKeyPath.toAbsolutePath().toFile();

            // Em dev/test, garante a existência das chaves antes de carregá-las.
            // Em produção (docker) não há gerador: as chaves devem estar montadas.
            AutoKeyGenerator generator = autoKeyGenerator.getIfAvailable();
            if (generator != null) {
                generator.generateKeysIfMissing();
            } else if (!privateKeyFile.exists() || !publicKeyFile.exists()) {
                throw new IllegalStateException(String.format(
                        "Chaves RSA não encontradas em %s e %s. Em produção as chaves devem ser "
                                + "montadas externamente (Docker Secret, Kubernetes Secret, Vault).",
                        privateKeyFile.getAbsolutePath(), publicKeyFile.getAbsolutePath()));
            }

            // Carregar chave privada
            byte[] privateKeyBytes = Files.readAllBytes(privateKeyPath);
            String privateKeyPem = new String(privateKeyBytes)
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            PKCS8EncodedKeySpec privateKeySpec = new PKCS8EncodedKeySpec(Decoders.BASE64.decode(privateKeyPem));
            PrivateKey privateKey = KeyFactory.getInstance("RSA").generatePrivate(privateKeySpec);

            // Carregar chave pública
            byte[] publicKeyBytes = Files.readAllBytes(publicKeyPath);
            String publicKeyPem = new String(publicKeyBytes)
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            X509EncodedKeySpec publicKeySpec = new X509EncodedKeySpec(Decoders.BASE64.decode(publicKeyPem));
            PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(publicKeySpec);

            // Criar entries com kid baseado no fingerprint
            String kid = computeKid(publicKey);
            Instant now = Instant.now();
            Instant notAfter = now.plusSeconds(properties.getRefreshTokenExpirationDays() * 24L * 60L * 60L);

            this.activePrivateKey = new PrivateKeyEntry(kid, privateKey, Instant.now(), notAfter);
            this.activePublicKeys = List.of(new PublicKeyEntry(kid, publicKey, Instant.now(), notAfter));

            log.info("Chaves RSA carregadas do filesystem (kid: {})", kid);
        } catch (Exception e) {
            log.error("Failed to load JWT keys from filesystem", e);
            throw new IllegalStateException("Could not load JWT keys from filesystem", e);
        }
    }

    private String computeKid(PublicKey publicKey) {
        try {
            byte[] modulusBytes = publicKey.getEncoded();
            // Usar fingerprint SHA-256 da chave pública como kid
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(modulusBytes);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash).substring(0, 16);
        } catch (Exception e) {
            // Fallback para UUID se falhar
            return UUID.randomUUID().toString().substring(0, 16);
        }
    }

    @Override
    public PrivateKeyEntry getActivePrivateKey() {
        return activePrivateKey;
    }

    @Override
    public Optional<PublicKeyEntry> getPublicKey(String kid) {
        return activePublicKeys.stream()
                .filter(entry -> entry.kid().equals(kid))
                .findFirst();
    }

    @Override
    public List<PublicKeyEntry> getActivePublicKeys() {
        return activePublicKeys;
    }
}