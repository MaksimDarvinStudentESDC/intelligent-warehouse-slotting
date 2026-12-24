package com.warehouse.slotting.controller;

import com.warehouse.slotting.dto.ApiErrorResponse;
import com.warehouse.slotting.dto.ApiErrorResponse.FieldError;
import com.warehouse.slotting.exception.UseCaseException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(UseCaseException.class)
    public ResponseEntity<ApiErrorResponse> handleUseCaseError(UseCaseException error,
                                                               HttpServletRequest request) {
        HttpStatus status = switch (error.kind()) {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        // Preserve the existing domain message, including placement conflict reasons.
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body(ApiErrorResponse.create(request, status, error.kind().name(), error.getMessage()));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                               HttpStatusCode status, WebRequest request) {
        if (!(request instanceof ServletWebRequest servletRequest)) {
            return super.handleExceptionInternal(ex, body, headers, status, request);
        }
        String code = ApiErrorResponse.statusCode(status);
        String message = ApiErrorResponse.safeMessage(status);
        List<FieldError> fields = List.of();
        if (status.is4xxClientError()) {
            if (ex instanceof MethodArgumentNotValidException validation) {
                code = "VALIDATION_ERROR";
                fields = safeFields(validation.getBindingResult().getFieldErrors());
                message = fields.isEmpty() ? "Request validation failed." : "Request validation failed: " +
                        fields.stream().map(field -> field.field() + ": " + field.message())
                                .collect(Collectors.joining("; "));
            } else if (ex instanceof HandlerMethodValidationException) {
                code = "VALIDATION_ERROR";
                message = "Request validation failed.";
            } else if (ex instanceof HttpMessageNotReadableException) {
                code = "MALFORMED_REQUEST";
                message = "Request body is missing, malformed or contains an invalid value.";
            } else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
                code = "INVALID_PARAMETER";
                message = "Invalid request parameter.";
                fields = List.of(new FieldError(mismatch.getName(), "Invalid value type."));
            } else if (ex instanceof MissingServletRequestParameterException missing) {
                code = "MISSING_PARAMETER";
                message = "Required request parameter is missing.";
                fields = List.of(new FieldError(missing.getParameterName(), "Required parameter."));
            } else if (ex instanceof MissingServletRequestPartException missing) {
                code = "MISSING_PART";
                message = "Required multipart request part is missing.";
                fields = List.of(new FieldError(missing.getRequestPartName(), "Required part."));
            } else if (ex.getClass() == ResponseStatusException.class) {
                // In this project explicit 4xx reasons are authored by services.
                String reason = ((ResponseStatusException) ex).getReason();
                if (reason != null && !reason.isBlank()) message = reason;
            }
        }
        ApiErrorResponse error = ApiErrorResponse.create(servletRequest.getRequest(), status, code, message, fields);
        if (status.is5xxServerError()) logFailure(ex, error);

        // Copy, rather than discard, framework response headers such as Allow and Accept.
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.putAll(headers);
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        return super.handleExceptionInternal(ex, error, jsonHeaders, status, request);
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Object> handleMultipartError(MultipartException ex, WebRequest request) {
        // MaxUploadSizeExceededException is handled more specifically by the superclass as 413.
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.FORBIDDEN, request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Object> handleAuthenticationFailure(AuthenticationException ex, WebRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return handleExceptionInternal(ex, null, headers, HttpStatus.UNAUTHORIZED, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpectedFailure(Exception ex, WebRequest request) {
        return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    private static List<FieldError> safeFields(List<org.springframework.validation.FieldError> errors) {
        // Do not serialize rejected values, validator arguments, or binding exception details.
        return errors.stream()
                .map(error -> new FieldError(error.getField(), validationMessage(error.getCode())))
                .distinct()
                .sorted(Comparator.comparing(FieldError::field).thenComparing(FieldError::message))
                .toList();
    }

    private static String validationMessage(String code) {
        if (code == null) return "Invalid value.";
        return switch (code) {
            case "NotNull", "NotBlank", "NotEmpty" -> "Required value.";
            case "Positive" -> "Must be greater than zero.";
            case "PositiveOrZero" -> "Must be zero or greater.";
            case "Negative" -> "Must be less than zero.";
            case "NegativeOrZero" -> "Must be zero or less.";
            case "Size", "Length" -> "Length or size is outside the allowed range.";
            case "Min", "Max", "DecimalMin", "DecimalMax", "Digits" -> "Number is outside the allowed range or precision.";
            case "Email", "Pattern", "typeMismatch" -> "Invalid format.";
            default -> "Invalid value.";
        };
    }

    private static void logFailure(Exception ex, ApiErrorResponse error) {
        LOG.atError().addKeyValue("event", "api.error")
                .addKeyValue("request_id", error.requestId())
                .addKeyValue("status", error.status())
                .addKeyValue("error_type", ex.getClass().getSimpleName())
                .log("Unexpected API failure");
    }
}
