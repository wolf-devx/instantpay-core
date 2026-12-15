package com.instantpay.core.presentation.dtos;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Value;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Response DTO seguindo RFC 7807 (Problem Details for HTTP APIs).
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Value
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ErrorResponse {

    @JsonProperty("type")
    String type;

    @JsonProperty("title")
    String title;

    @JsonProperty("status")
    int status;

    @JsonProperty("detail")
    String detail;

    @JsonProperty("instance")
    String instance;

    @JsonProperty("trace_id")
    String traceId;

    @JsonProperty("timestamp")
    Instant timestamp;

    @JsonProperty("errors")
    Map<String, Object> errors;

    public static ErrorResponse of(String type, String title, int status, String detail, String instance) {
        return new ErrorResponse(type, title, status, detail, instance, null, Instant.now(), null);
    }

    public static ErrorResponse of(String type, String title, int status, String detail, String instance, String traceId) {
        return new ErrorResponse(type, title, status, detail, instance, traceId, Instant.now(), null);
    }

    public static ErrorResponse validationError(String instance, String traceId, Map<String, Object> errors) {
        return new ErrorResponse(
                "https://instantpay.core/errors/validation-error",
                "Validation Error",
                400,
                "Um ou mais campos de validação falharam",
                instance,
                traceId,
                Instant.now(),
                errors
        );
    }
}