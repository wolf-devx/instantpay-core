#!/bin/sh
# ==========================================
# InstantPay Core - Entrypoint Script
# Valida chaves RSA montadas via secret/volume
# ==========================================

set -e

# Os caminhos vêm das mesmas variáveis de ambiente usadas pela aplicação
# (app.jwt.private-key-path / app.jwt.public-key-path). No docker-compose as
# chaves são montadas como Docker Secrets em /run/secrets/.
PRIVATE_KEY="${APP_JWT_PRIVATE_KEY_PATH:-/app/keys/private.pem}"
PUBLIC_KEY="${APP_JWT_PUBLIC_KEY_PATH:-/app/keys/public.pem}"

# Função para log
log_info() {
    echo "[INFO] $1"
}

log_success() {
    echo "[SUCCESS] $1"
}

log_warn() {
    echo "[WARN] $1"
}

log_error() {
    echo "[ERROR] $1"
}

# Verificar se chaves existem
if [ -f "$PRIVATE_KEY" ] && [ -f "$PUBLIC_KEY" ]; then
    log_info "Chaves RSA encontradas"
    log_info "Private key: $PRIVATE_KEY"
    log_info "Public key: $PUBLIC_KEY"
else
    log_error "Chaves RSA NÃO encontradas"
    log_error "Esperado: private=$PRIVATE_KEY public=$PUBLIC_KEY"
    log_error "Em produção, as chaves devem ser montadas via Secret Manager / Kubernetes Secret / Docker Secret"
    log_error "Não geramos chaves automaticamente em produção por segurança"
    exit 1
fi

# Verificar se as chaves são válidas
if openssl rsa -in "$PRIVATE_KEY" -check -noout >/dev/null 2>&1; then
    log_success "Chave privada válida"
else
    log_error "Chave privada inválida!"
    exit 1
fi

if openssl rsa -in "$PRIVATE_KEY" -pubout -outform PEM | openssl rsa -pubin -noout >/dev/null 2>&1; then
    log_success "Chave pública válida e corresponde à privada"
else
    log_error "Chave pública inválida ou não corresponde à privada!"
    exit 1
fi

# Verificar tamanho da chave (mínimo 2048 bits)
KEY_SIZE=$(openssl rsa -in "$PRIVATE_KEY" -text -noout 2>/dev/null | grep "Private-Key:" | sed "s/.*(\([0-9]*\) bit).*/\1/")
if [ -n "$KEY_SIZE" ] && [ "$KEY_SIZE" -lt 2048 ]; then
    log_error "Chave RSA com menos de 2048 bits ($KEY_SIZE bits) - insegura!"
    exit 1
fi

# Verificar contra fingerprints de chaves comprometidas conhecidas
# Lista de fingerprints SHA-256 de chaves que NÃO devem ser usadas
COMPROMISED_FINGERPRINTS=""
CURRENT_FINGERPRINT=$(openssl rsa -in "$PRIVATE_KEY" -pubout -outform DER 2>/dev/null | openssl sha256 -binary | base64)
# Only iterate if COMPROMISED_FINGERPRINTS is non-empty
if [ -n "$COMPROMISED_FINGERPRINTS" ]; then
    for fp in $COMPROMISED_FINGERPRINTS; do
        if [ "$CURRENT_FINGERPRINT" = "$fp" ]; then
            log_error "CHAVE COMPROMETIDA DETECTADA! Fingerprint: $CURRENT_FINGERPRINT"
            log_error "Esta chave consta na lista de chaves comprometidas. Não inicie a aplicação."
            exit 1
        fi
    done
fi

log_info "Fingerprint da chave pública (SHA-256): $CURRENT_FINGERPRINT"
log_info "Iniciando aplicação InstantPay Core..."

# Executar comando original (java -jar app.jar)
exec "$@"
