package com.manzilflow.common.exception;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import com.manzilflow.customer.service.InvalidDeliveryOtpException;
import com.manzilflow.document.exception.DocumentStorageException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    // Exception messages can carry user input or SQL values, so only types are logged.
    private static void logHandled(HttpStatus status, Exception exception) {
        if (status.is5xxServerError()) {
            log.error("event=api.exception status={} type={}",
                    status.value(), exception.getClass().getName(), exception);
        } else {
            log.warn("event=api.exception status={} type={}",
                    status.value(), exception.getClass().getName());
        }
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Map<String, String>> handleBadCredentials(
            BadCredentialsException exception) {
        logHandled(HttpStatus.UNAUTHORIZED, exception);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Invalid credentials"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(
            IllegalArgumentException exception) {
        logHandled(HttpStatus.BAD_REQUEST, exception);
        return ResponseEntity.badRequest()
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(
            ResourceNotFoundException exception) {
        logHandled(HttpStatus.NOT_FOUND, exception);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(DataConflictException.class)
    public ResponseEntity<Map<String, String>> handleDataConflict(
            DataConflictException exception) {
        logHandled(HttpStatus.CONFLICT, exception);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(InvalidDeliveryOtpException.class)
    public ResponseEntity<Map<String, String>> handleInvalidDeliveryOtp(
            InvalidDeliveryOtpException exception) {
        logHandled(HttpStatus.BAD_REQUEST, exception);
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> handleRateLimitExceeded(
            RateLimitExceededException exception) {
        logHandled(HttpStatus.TOO_MANY_REQUESTS, exception);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(OtpDeliveryUnavailableException.class)
    public ResponseEntity<Map<String, String>> handleOtpDeliveryUnavailable(
            OtpDeliveryUnavailableException exception) {
        logHandled(HttpStatus.SERVICE_UNAVAILABLE, exception);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(DocumentStorageException.class)
    public ResponseEntity<Map<String, String>> handleDocumentStorage(
            DocumentStorageException exception) {
        // Logged with its cause so the storage provider's reason is visible.
        logHandled(HttpStatus.SERVICE_UNAVAILABLE, exception);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "File storage is unavailable. Please try again later."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleConflict(
            DataIntegrityViolationException exception) {
        logHandled(HttpStatus.CONFLICT, exception);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "The requested change conflicts with existing data"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        logHandled(HttpStatus.BAD_REQUEST, exception);
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .orElse("Invalid request");
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        logHandled(HttpStatus.PAYLOAD_TOO_LARGE, exception);
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("error", "Upload exceeds the configured size limit"));
    }
}
