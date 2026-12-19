package com.instantpay.core.infrastructure.security;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Base64;

/**
 * Gerador automático de chaves RSA para ambientes locais/test sem chaves pré-existentes.
 *
 * <p>Executado apenas nos profiles "local" e "test" quando as chaves não existem.
 * Em produção/docker, as chaves devem ser geradas externamente e montadas via
 * volume/secret (validadas pelo {@code docker-entrypoint.sh}).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@Profile({"local", "test"})
@RequiredArgsConstructor
public class AutoKeyGenerator {

    private static final Logger log = LoggerFactory.getLogger(AutoKeyGenerator.class);

    private final JwtProperties properties;

    /**
     * Gera o par de chaves RSA se ainda não existir.
     *
     * <p>Idempotente: chamado tanto pelo ciclo de vida do bean quanto pelo
     * {@link FileSystemKeyStore} antes de carregar as chaves.
     */
    @PostConstruct
    public void generateKeysIfMissing() {
        try {
            Path privateKeyPath = properties.getPrivateKeyPath();
            Path publicKeyPath = properties.getPublicKeyPath();
            File privateKeyFile = privateKeyPath.toAbsolutePath().toFile();
            File publicKeyFile = publicKeyPath.toAbsolutePath().toFile();

            // Se ambos existem, não fazer nada
            if (privateKeyFile.exists() && publicKeyFile.exists()) {
                log.info("Chaves RSA já existem em: {}", privateKeyFile.getParentFile().getAbsolutePath());
                validateExistingKeys(privateKeyFile, publicKeyFile);
                return;
            }

            log.warn("Chaves RSA não encontradas em {}. Gerando automaticamente...", privateKeyFile.getParentFile());

            // Criar diretório se não existir
            File keysDir = privateKeyFile.getParentFile();
            if (!keysDir.exists() && !keysDir.mkdirs()) {
                throw new IllegalStateException("Não foi possível criar o diretório de chaves: " + keysDir);
            }

            // Gerar par de chaves RSA 2048 bits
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

            // Definir permissões (apenas Unix-like)
            if (File.separatorChar == '/') {
                privateKeyFile.setReadable(true, false);
                privateKeyFile.setWritable(true, false);
                privateKeyFile.setExecutable(false, false);
                publicKeyFile.setReadable(true, false);
                publicKeyFile.setWritable(true, false);
                publicKeyFile.setExecutable(false, false);
            }

            log.info("Chaves RSA geradas automaticamente com sucesso!");
            log.info("Private key: {}", privateKeyFile.getAbsolutePath());
            log.info("Public key: {}", publicKeyFile.getAbsolutePath());

            // Validar chaves geradas
            validateExistingKeys(privateKeyFile, publicKeyFile);

        } catch (Exception e) {
            log.error("Erro ao gerar chaves RSA automaticamente: {}", e.getMessage(), e);
            throw new IllegalStateException("Falha ao gerar chaves RSA", e);
        }
    }

    private void validateExistingKeys(File privateKeyFile, File publicKeyFile) throws Exception {
        // Validar que a chave privada pode ser lida
        byte[] privateKeyBytes = Files.readAllBytes(privateKeyFile.toPath());
        String privateKeyPem = new String(privateKeyBytes)
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");

        // Validar que a chave pública pode ser lida
        byte[] publicKeyBytes = Files.readAllBytes(publicKeyFile.toPath());
        String publicKeyPem = new String(publicKeyBytes)
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");

        log.debug("Chaves RSA validadas - Private: {} chars, Public: {} chars",
                privateKeyPem.length(), publicKeyPem.length());
    }
}
