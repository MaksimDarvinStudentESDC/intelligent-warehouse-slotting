package com.warehouse.slotting.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Backward-compatible API error envelope. requestId identifies this error occurrence;
 * it is not a distributed trace identifier.
 */
public record ApiErrorResponse(
        @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime timestamp,
        int status,
        String error,
        String path,
        String message,
        String code,
        List<FieldError> fieldErrors,
        String requestId
) {
    public record FieldError(String field, String message) {}

    public static ApiErrorResponse create(HttpServletRequest request, HttpStatusCode status,
                                          String code, String message, List<FieldError> fieldErrors) {
        HttpStatus known = HttpStatus.resolve(status.value());
        return new ApiErrorResponse(OffsetDateTime.now(ZoneOffset.UTC), status.value(),
                known == null ? "HTTP " + status.value() : known.getReasonPhrase(),
                request.getRequestURI(), message, code, List.copyOf(fieldErrors), UUID.randomUUID().toString());
    }

    public static ApiErrorResponse create(HttpServletRequest request, HttpStatusCode status,
                                          String code, String message) {
        return create(request, status, code, message, List.of());
    }

    public static String statusCode(HttpStatusCode status) {
        if (status.is5xxServerError()) return "INTERNAL_ERROR";
        return switch (status.value()) {
            case 401 -> "UNAUTHENTICATED";
            case 403 -> "FORBIDDEN";
            case 404 -> "NOT_FOUND";
            case 409 -> "CONFLICT";
            case 413 -> "PAYLOAD_TOO_LARGE";
            default -> {
                HttpStatus known = HttpStatus.resolve(status.value());
                yield known == null ? "HTTP_" + status.value() : known.name();
            }
        };
    }

    public static String safeMessage(HttpStatusCode status) {
        if (status.is5xxServerError()) return "An unexpected server error occurred.";
        return switch (status.value()) {
            case 400 -> "Invalid request.";
            case 401 -> "Authentication required or credentials are invalid.";
            case 403 -> "You do not have permission to perform this action.";
            case 404 -> "Resource not found.";
            case 405 -> "HTTP method is not supported for this resource.";
            case 406 -> "Requested response media type is not supported.";
            case 409 -> "The current state does not allow this operation.";
            case 413 -> "The uploaded file or request exceeds the supported size.";
            case 415 -> "Request media type is not supported.";
            default -> {
                HttpStatus known = HttpStatus.resolve(status.value());
                yield known == null ? "Request failed." : known.getReasonPhrase();
            }
        };
    }
}
