# ==========================================
# Dockerfile Multi-stage para InstantPay Core
# ==========================================

# ---- Stage 1: Build ----
FROM maven:3.9.8-eclipse-temurin-21-alpine AS builder

WORKDIR /app

# Copiar arquivos de build primeiro (cache de dependências)
COPY pom.xml .
COPY src/main/resources/db/migration ./src/main/resources/db/migration

# Baixar dependências (cache layer)
RUN mvn dependency:go-offline -B

# Copiar código fonte
COPY src ./src

# Build da aplicação (pular testes no build da imagem)
RUN mvn clean package -DskipTests -B

# ---- Stage 2: Runtime ----
FROM eclipse-temurin:21-jre-alpine

# Instalar ferramentas necessárias (inclui openssl para geração de chaves)
RUN apk add --no-cache \
    curl \
    openssl \
    tzdata \
    && cp /usr/share/zoneinfo/America/Sao_Paulo /etc/localtime \
    && echo "America/Sao_Paulo" > /etc/timezone

# Criar usuário não-root para segurança
RUN addgroup -g 1000 -S instantpay && \
    adduser -u 1000 -S instantpay -G instantpay

WORKDIR /app

# Copiar JAR pré-construído localmente (evita problemas de cache do Docker)
COPY target/instantpay-core-*.jar app.jar

# Copiar script de entrypoint
COPY --chown=instantpay:instantpay docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod +x /app/docker-entrypoint.sh

# Criar diretório para chaves JWT
RUN mkdir -p /app/keys && chown -R instantpay:instantpay /app

# Mudar para usuário não-root
USER instantpay:instantpay

# Expor porta da aplicação (actuator em /api/actuator)
EXPOSE 8080

# Health check (considera o server.servlet.context-path=/api)
# start-period generoso: a JVM + Hibernate + Flyway levam ~60-120s em
# ambientes com CPU limitada; sem isso o container seria marcado "unhealthy"
# antes de o app ficar pronto.
HEALTHCHECK --interval=30s --timeout=10s --start-period=120s --retries=3 \
    CMD curl -f http://localhost:8080/api/actuator/health/liveness || exit 1

# JVM Options otimizadas para containers
ENV JAVA_OPTS="-XX:+UseContainerSupport \
    -XX:MaxRAMPercentage=75.0 \
    -XX:InitialRAMPercentage=50.0 \
    -XX:+UnlockExperimentalVMOptions \
    -Djava.security.egd=file:/dev/./urandom \
    -Dspring.profiles.active=docker"

# Entrypoint gera chaves RSA automaticamente se não existirem
ENTRYPOINT ["/app/docker-entrypoint.sh"]
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]