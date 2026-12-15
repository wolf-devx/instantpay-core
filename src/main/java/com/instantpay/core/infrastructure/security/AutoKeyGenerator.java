package com.instantpay.core.infrastructure.security;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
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
 * Gerador automático de chaves RSA para ambientes locais/docker sem chaves pré-existentes.
 *
 * <p>Executado apenas nos profiles "local" e "docker" quando as chaves não existem.
 * Em produção, as chaves devem ser geradas externamente e montadas via volume/secret.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@Profile({"local", "docker"})
@RequiredArgsConstructor
@Slf4j
public class AutoKeyGenerator {

    @Value("${app.jwt.private-key-path:keys/private.pem}")
    private Resource privateKeyResource;

    @Value("${app.jwt.public-key-path:keys/public.pem}")
    private Resource publicKeyResource;

    @PostConstruct
    public void generateKeysIfMissing() {
        try {
            File privateKeyFile = privateKeyResource.getFile();
            File publicKeyFile = publicKeyResource.getFile();

            // Se ambos existem, não fazer nada
            if (privateKeyFile.exists() && publicKeyFile.exists()) {
                log.info("Chaves RSA já existem em: {}", privateKeyFile.getParentFile().getAbsolutePath());
                validateExistingKeys(privateKeyFile, publicKeyFile);
                return;
            }

            log.warn("Chaves RSA não encontradas. Gerando automaticamente...");

            // Criar diretório se não existir
            File keysDir = privateKeyFile.getParentFile();
            if (!keysDir.exists()) {
                boolean created = keysDir.mkdirs();
                if (created) {
                    log.info("Diretório de chaves criado: {}", keysDir.getAbsolutePath());
                }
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