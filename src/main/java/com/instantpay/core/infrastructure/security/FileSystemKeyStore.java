package com.instantpay.core.infrastructure.security;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.io.Decoders;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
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
 * <p>Carrega chaves de arquivos PEM. Em perfis de desenvolvimento/teste,
 * gera chaves automaticamente se não existirem.
 *
 * <p>Em produção, recomenda-se usar {@link VaultKeyStore} ou implementação
 * baseada em KMS/HSM.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@Profile({"local", "test"})
@RequiredArgsConstructor
public class FileSystemKeyStore implements KeyStorePort {

    private static final Logger log = LoggerFactory.getLogger(FileSystemKeyStore.class);

    private final JwtProperties properties;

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

            // Se chaves não existem, gerar automaticamente (apenas dev/test)
            if (!privateKeyFile.exists() || !publicKeyFile.exists()) {
                log.warn("Chaves RSA não encontradas em {}. Gerando automaticamente para perfil de desenvolvimento...",
                        privateKeyFile.getParentFile());
                generateKeys(privateKeyFile, publicKeyFile);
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

    private void generateKeys(File privateKeyFile, File publicKeyFile) throws Exception {
        File keysDir = privateKeyFile.getParentFile();
        if (!keysDir.exists() && !keysDir.mkdirs()) {
            throw new IllegalStateException("Não foi possível criar o diretório de chaves: " + keysDir);
        }

        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
        keyGen.initialize(2048);
        KeyPair keyPair = keyGen.generateKeyPair();

        PrivateKey privateKey = keyPair.getPrivate();
        PublicKey publicKey = keyPair.getPublic();

        // Salvar chave privada (PKCS#8)
        try (FileOutputStream fos = new FileOutputStream(privateKeyFile)) {
            String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n" +
                    Base64.getEncoder().encodeToString(privateKey.getEncoded()) +
                    "\n-----END PRIVATE KEY-----";
            fos.write(privateKeyPem.getBytes());
        }

        // Salvar chave pública (X.509)
        try (FileOutputStream fos = new FileOutputStream(publicKeyFile)) {
            String publicKeyPem = "-----BEGIN PUBLIC KEY-----\n" +
                    Base64.getEncoder().encodeToString(publicKey.getEncoded()) +
                    "\n-----END PUBLIC KEY-----";
            fos.write(publicKeyPem.getBytes());
        }

        // Permissões (apenas Unix-like)
        if (File.separatorChar == '/') {
            privateKeyFile.setReadable(true, false);
            privateKeyFile.setWritable(true, false);
            privateKeyFile.setExecutable(false, false);
            publicKeyFile.setReadable(true, false);
            publicKeyFile.setWritable(true, false);
            publicKeyFile.setExecutable(false, false);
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