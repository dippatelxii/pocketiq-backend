package com.pocketiq.exception;

import com.pocketiq.dto.ErrorResponse;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import tools.jackson.databind.exc.MismatchedInputException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns expected errors into one JSON shape. Anything not handled here falls through to Spring
 * Boot's default error response, which carries no exception message or stack trace.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }

        return respond(HttpStatus.BAD_REQUEST, "Please correct the highlighted fields", request, fieldErrors);
    }

    /** Malformed JSON, or a value of the wrong type such as an unknown category or an invalid date. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException ex, HttpServletRequest request) {

        if (ex.getCause() instanceof MismatchedInputException cause && !cause.getPath().isEmpty()) {
            String field = cause.getPath().getLast().getPropertyName();
            if (field != null) {
                return respond(HttpStatus.BAD_REQUEST, "Please correct the highlighted fields", request,
                        Map.of(field, describeExpectedValue(cause.getTargetType())));
            }
        }

        return respond(HttpStatus.BAD_REQUEST, "The request body is missing or is not valid JSON", request, Map.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleInvalidParameter(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {

        return respond(HttpStatus.BAD_REQUEST, "Invalid value for '" + ex.getName() + "'", request, Map.of());
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(
            InvalidRequestException ex, HttpServletRequest request) {

        return respond(HttpStatus.BAD_REQUEST, ex.getMessage(), request, ex.getFieldErrors());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(
            ResourceNotFoundException ex, HttpServletRequest request) {

        return respond(HttpStatus.NOT_FOUND, ex.getMessage(), request, Map.of());
    }

    /** For example, two simultaneous requests that both create the same student's profile. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(HttpServletRequest request) {

        return respond(HttpStatus.CONFLICT, "This conflicts with existing data. Please refresh and try again",
                request, Map.of());
    }

    private String describeExpectedValue(Class<?> type) {
        if (type != null && type.isEnum()) {
            return "Must be one of " + Arrays.toString(type.getEnumConstants());
        }
        if (type == LocalDate.class) {
            return "Must be a valid date in YYYY-MM-DD format";
        }
        if (type == BigDecimal.class) {
            return "Must be a number";
        }
        return "Invalid value";
    }

    private ResponseEntity<ErrorResponse> respond(
            HttpStatus status, String message, HttpServletRequest request, Map<String, String> fieldErrors) {

        return ResponseEntity.status(status).body(new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI(),
                fieldErrors
        ));
    }
}
