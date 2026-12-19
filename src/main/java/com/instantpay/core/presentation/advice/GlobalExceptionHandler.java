package com.instantpay.core.presentation.advice;

import com.instantpay.core.domain.exception.*;
import com.instantpay.core.presentation.dtos.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Manipulador global de exceções seguindo RFC 7807 (Problem Details).
 *
 * <p>Mapeia exceções de domínio e framework para respostas padronizadas.
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String BASE_ERROR_URI = "https://instantpay.core/errors/";

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUserAlreadyExists(
            UserAlreadyExistsException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("User already exists: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.CONFLICT, "user-already-exists", "User Already Exists",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(InvalidDocumentException.class)
    public ResponseEntity<ErrorResponse> handleInvalidDocument(
            InvalidDocumentException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Invalid document: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "invalid-document", "Invalid Document",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(
            InvalidCredentialsException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Invalid credentials - traceId: {}", traceId);
        return buildResponse(HttpStatus.UNAUTHORIZED, "invalid-credentials", "Invalid Credentials",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(UserInactiveException.class)
    public ResponseEntity<ErrorResponse> handleUserInactive(
            UserInactiveException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("User inactive - traceId: {}", traceId);
        return buildResponse(HttpStatus.FORBIDDEN, "user-inactive", "User Inactive",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(WalletNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleWalletNotFound(
            WalletNotFoundException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Wallet not found: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.NOT_FOUND, "wallet-not-found", "Wallet Not Found",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(InvalidAmountException.class)
    public ResponseEntity<ErrorResponse> handleInvalidAmount(
            InvalidAmountException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Invalid amount: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "invalid-amount", "Invalid Amount",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<ErrorResponse> handleInsufficientBalance(
            InsufficientBalanceException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Insufficient balance: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY, "insufficient-balance", "Insufficient Balance",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(SelfTransferNotAllowedException.class)
    public ResponseEntity<ErrorResponse> handleSelfTransfer(
            SelfTransferNotAllowedException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Self transfer attempted - traceId: {}", traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "self-transfer-not-allowed", "Self Transfer Not Allowed",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(MerchantCannotSendException.class)
    public ResponseEntity<ErrorResponse> handleMerchantCannotSend(
            MerchantCannotSendException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Merchant cannot send transfer - traceId: {}", traceId);
        return buildResponse(HttpStatus.FORBIDDEN, "merchant-cannot-send", "Merchant Cannot Send",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(AntifraudRejectedException.class)
    public ResponseEntity<ErrorResponse> handleAntifraudRejected(
            AntifraudRejectedException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Antifraud rejected: {} - traceId: {}", ex.getMessage(), traceId);

        Map<String, Object> extra = new HashMap<>();
        extra.put("antifraudTransactionId", ex.getAntifraudTransactionId());
        extra.put("reason", ex.getReason());
        extra.put("riskScore", ex.getRiskScore());

        ErrorResponse response = ErrorResponse.of(
                BASE_ERROR_URI + "antifraud-rejected",
                "Antifraud Rejected",
                HttpStatus.UNPROCESSABLE_ENTITY.value(),
                ex.getMessage(),
                request.getRequestURI(),
                traceId
        );

        // Create new ErrorResponse with extra fields
        ErrorResponse responseWithExtra = new ErrorResponse(
                "https://instantpay.core/errors/antifraud-rejected",
                "Antifraud Rejected",
                HttpStatus.UNPROCESSABLE_ENTITY.value(),
                ex.getMessage(),
                request.getRequestURI(),
                traceId,
                Instant.now(),
                extra
        );

        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(responseWithExtra);
    }

    @ExceptionHandler(AntifraudUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleAntifraudUnavailable(
            AntifraudUnavailableException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.error("Antifraud unavailable: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "antifraud-unavailable",
                "Antifraud Service Unavailable", ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(AntifraudTimeoutException.class)
    public ResponseEntity<ErrorResponse> handleAntifraudTimeout(
            AntifraudTimeoutException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.error("Antifraud timeout: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.GATEWAY_TIMEOUT, "antifraud-timeout",
                "Antifraud Timeout", ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(PayeeNotFoundException.class)
    public ResponseEntity<ErrorResponse> handlePayeeNotFound(
            PayeeNotFoundException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Payee not found: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.NOT_FOUND, "payee-not-found", "Payee Not Found",
                ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ErrorResponse> handleIdempotencyConflict(
            IdempotencyConflictException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.info("Idempotency request still in progress: {} - traceId: {}", ex.getMessage(), traceId);
        ErrorResponse body = ErrorResponse.of(
                BASE_ERROR_URI + "idempotency-conflict",
                "Idempotency Key In Progress",
                HttpStatus.CONFLICT.value(),
                "Requisição com a mesma Idempotency-Key ainda está em processamento",
                request.getRequestURI(),
                traceId
        );
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header("Retry-After", "1")
                .body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationErrors(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        Map<String, Object> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.put(error.getField(), error.getDefaultMessage());
        }
        log.warn("Validation error: {} - traceId: {}", errors, traceId);
        return ResponseEntity.badRequest().body(ErrorResponse.validationError(
                request.getRequestURI(), traceId, errors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        Map<String, Object> errors = new HashMap<>();
        ex.getConstraintViolations().forEach(v ->
                errors.put(v.getPropertyPath().toString(), v.getMessage())
        );
        log.warn("Constraint violation: {} - traceId: {}", errors, traceId);
        return ResponseEntity.badRequest().body(ErrorResponse.validationError(
                request.getRequestURI(), traceId, errors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Malformed JSON request - traceId: {}", traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "malformed-request", "Malformed Request",
                "Corpo da requisição inválido ou mal formatado", request, traceId);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Type mismatch: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "type-mismatch", "Type Mismatch",
                String.format("Parâmetro '%s' deve ser do tipo %s",
                        ex.getName(), ex.getRequiredType().getSimpleName()), request, traceId);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(
            MissingRequestHeaderException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Missing header: {} - traceId: {}", ex.getHeaderName(), traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "missing-header", "Missing Header",
                String.format("Header obrigatório ausente: %s", ex.getHeaderName()), request, traceId);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.error("Data integrity violation: {}", ex.getMessage(), ex);

        String message = "Violação de integridade de dados";
        HttpStatus status = HttpStatus.CONFLICT;

        if (ex.getMessage() != null && ex.getMessage().contains("uk_users_document")) {
            message = "Documento já cadastrado";
        } else if (ex.getMessage() != null && ex.getMessage().contains("uk_users_email")) {
            message = "E-mail já cadastrado";
        } else if (ex.getMessage() != null
                && (ex.getMessage().contains("uk_transfers_idempotency_key")
                || ex.getMessage().contains("uk_transfers_payer_idempotency"))) {
            message = "Chave de idempotência já utilizada";
        } else if (ex.getMessage() != null && ex.getMessage().contains("chk_transfers_different_wallets")) {
            message = "Não é permitido transferir para a mesma carteira";
        } else if (isStringTruncation(ex)) {
            // SQLState 22001: valor maior que o previsto para a coluna.
            // A entrada do cliente já é validada na borda, portanto trata-se de
            // falha interna de mapeamento — não de conflito de estado.
            message = "Dados enviados excedem o limite suportado";
            status = HttpStatus.UNPROCESSABLE_ENTITY;
        }

        return buildResponse(status, "data-integrity-violation",
                "Data Integrity Violation", message, request, traceId);
    }

    /**
     * Verifica se a violação corresponde a truncamento de string
     * (SQLState {@code 22001}).
     */
    private boolean isStringTruncation(DataIntegrityViolationException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof java.sql.SQLException sqlEx) {
                return "22001".equals(sqlEx.getSQLState());
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * Conflito de concorrência otimista: outra transação alterou o registro
     * entre a leitura e a gravação. Deve ser tratado com nova tentativa, e
     * nunca como erro interno genérico.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLocking(
            ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Optimistic lock conflict - traceId: {}", traceId);
        return buildResponse(HttpStatus.CONFLICT, "concurrent-update", "Concurrent Update",
                "O recurso foi atualizado por outra requisição. Repita a operação.",
                request, traceId);
    }

    @ExceptionHandler(TransferNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleTransferNotFound(
            TransferNotFoundException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Transfer not found: {} - traceId: {}", ex.getMessage(), traceId);
        return buildResponse(HttpStatus.NOT_FOUND, "transfer-not-found", "Transfer Not Found",
                ex.getMessage(), request, traceId);
    }

    /**
     * Limite de requisições excedido (rate limiting).
     */
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateLimitExceeded(
            RateLimitExceededException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Rate limit exceeded - traceId: {}", traceId);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(ex.getRetryAfterSeconds()))
                .body(ErrorResponse.of(
                        BASE_ERROR_URI + "rate-limit-exceeded",
                        "Too Many Requests",
                        HttpStatus.TOO_MANY_REQUESTS.value(),
                        ex.getMessage(),
                        request.getRequestURI(),
                        traceId
                ));
    }

    /**
     * Chave de idempotência ausente ou inválida.
     */
    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    public ResponseEntity<ErrorResponse> handleInvalidIdempotencyKey(
            InvalidIdempotencyKeyException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Invalid idempotency key - traceId: {}", traceId);
        return buildResponse(HttpStatus.BAD_REQUEST, "invalid-idempotency-key",
                "Invalid Idempotency Key", ex.getMessage(), request, traceId);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Access denied - traceId: {}", traceId);
        return buildResponse(HttpStatus.FORBIDDEN, "access-denied", "Access Denied",
                "Acesso negado", request, traceId);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(
            BadCredentialsException ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.warn("Bad credentials - traceId: {}", traceId);
        return buildResponse(HttpStatus.UNAUTHORIZED, "bad-credentials", "Bad Credentials",
                "Credenciais inválidas", request, traceId);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(
            Exception ex, HttpServletRequest request) {
        String traceId = getTraceId(request);
        log.error("Unexpected error - traceId: {}", traceId, ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error",
                "Internal Server Error", "Erro interno do servidor", request, traceId);
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String errorType,
                                                         String title, String detail,
                                                         HttpServletRequest request, String traceId) {
        ErrorResponse response = ErrorResponse.of(
                BASE_ERROR_URI + errorType,
                title,
                status.value(),
                detail,
                request.getRequestURI(),
                traceId
        );
        return ResponseEntity.status(status).body(response);
    }

    private String getTraceId(HttpServletRequest request) {
        String traceId = request.getHeader("X-Correlation-ID");
        if (traceId == null) {
            traceId = request.getHeader("X-Request-ID");
        }
        if (traceId == null) {
            traceId = UUID.randomUUID().toString();
        }
        return traceId;
    }
}