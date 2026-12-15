#!/bin/bash
# ==========================================
# InstantPay Core - Entrypoint Script
# Gera chaves RSA automaticamente se não existirem
# ==========================================

set -e

KEYS_DIR="/app/keys"
PRIVATE_KEY="$KEYS_DIR/private.pem"
PUBLIC_KEY="$KEYS_DIR/public.pem"

# Função para log colorido
log_info() {
    echo -e "\033[1;34m[INFO]\033[0m $1"
}

log_success() {
    echo -e "\033[1;32m[SUCCESS]\033[0m $1"
}

log_warn() {
    echo -e "\033[1;33m[WARN]\033[0m $1"
}

log_error() {
    echo -e "\033[1;31m[ERROR]\033[0m $1"
}

# Verificar se chaves existem
if [[ -f "$PRIVATE_KEY" && -f "$PUBLIC_KEY" ]]; then
    log_info "Chaves RSA encontradas em $KEYS_DIR"
    log_info "Private key: $(ls -la $PRIVATE_KEY)"
    log_info "Public key: $(ls -la $PUBLIC_KEY)"
else
    log_warn "Chaves RSA não encontradas. Gerando automaticamente..."
    
    # Criar diretório
    mkdir -p "$KEYS_DIR"
    
    # Gerar par de chaves RSA 2048 bits
    log_info "Gerando chave privada RSA 2048 bits..."
    openssl genrsa -out "$PRIVATE_KEY" 2048
    
    log_info "Extraindo chave pública..."
    openssl rsa -in "$PRIVATE_KEY" -pubout -out "$PUBLIC_KEY"
    
    # Ajustar permissões
    chmod 600 "$PRIVATE_KEY"
    chmod 644 "$PUBLIC_KEY"
    
    log_success "Chaves RSA geradas com sucesso!"
    log_info "Private key: $PRIVATE_KEY"
    log_info "Public key: $PUBLIC_KEY"
    
    # Mostrar fingerprint para verificação
    openssl rsa -in "$PRIVATE_KEY" -pubout -outform DER | openssl sha256 -binary | base64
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

log_info "Iniciando aplicação InstantPay Core..."

# Executar comando original (java -jar app.jar)
exec "$@"