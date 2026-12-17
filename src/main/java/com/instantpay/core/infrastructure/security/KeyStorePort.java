package com.instantpay.core.infrastructure.security;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Porta para armazenamento e recuperação de chaves criptográficas.
 *
 * <p>Abstrai o armazenamento de chaves RSA, permitindo implementações baseadas em:
 * <ul>
 *   <li>Sistema de arquivos ({@link FileSystemKeyStore})</li>
 *   <li>HashiCorp Vault ({@link VaultKeyStore})</li>
 *   <li>AWS KMS / Azure Key Vault / GCP KMS</li>
 *   <li>HSM (Hardware Security Module)</li>
 * </ul>
 *
 * <p>Suporta rotação de chaves mantendo múltiplas chaves ativas simultaneamente
 * durante o período de graça (grace period).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
public interface KeyStorePort {

    /**
     * Obtém a chave privada ativa para assinatura de novos tokens.
     *
     * @return entrada com chave privada e metadados
     */
    PrivateKeyEntry getActivePrivateKey();

    /**
     * Obtém chave pública pelo Key ID (kid).
     *
     * @param kid Key ID do token JWT
     * @return entrada com chave pública, ou empty se kid desconhecido
     */
    Optional<PublicKeyEntry> getPublicKey(String kid);

    /**
     * Obtém todas as chaves públicas ativas (para endpoint JWKS).
     *
     * @return lista de chaves públicas ativas
     */
    List<PublicKeyEntry> getActivePublicKeys();

    /**
     * Entrada de chave privada com metadados.
     *
     * @param kid           Key ID único
     * @param key           Chave privada RSA
     * @param notBefore     Início de validade
     * @param notAfter      Fim de validade (expiração)
     */
    record PrivateKeyEntry(String kid, PrivateKey key, Instant notBefore, Instant notAfter) {}

    /**
     * Entrada de chave pública com metadados.
     *
     * @param kid           Key ID único
     * @param key           Chave pública RSA
     * @param notBefore     Início de validade
     * @param notAfter      Fim de validade (expiração)
     */
    record PublicKeyEntry(String kid, PublicKey key, Instant notBefore, Instant notAfter) {}
}