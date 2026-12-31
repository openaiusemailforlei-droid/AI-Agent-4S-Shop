package com.foursshop.agent.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.stream.Collectors;

/**
 * Converts application exceptions into a consistent, non-sensitive HTTP error contract.
 *
 * <p>Internal exception messages and stack traces are logged server-side and are
 * never exposed to the browser. Validation errors may expose safe field-level
 * messages so the user can correct the request.</p>
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /**
     * Maps invalid login credentials to HTTP 401.
     *
     * @param exception authentication failure raised by AuthenticationService
     * @param request current servlet request
     * @return safe unauthorized error response
     * @implNote Called by Spring MVC exception resolution for failed login attempts.
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiError> handleBadCredentials(
            BadCredentialsException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.UNAUTHORIZED, "用户名或密码不正确。", request);
    }

    /**
     * Maps authenticated users without the required role to HTTP 403.
     *
     * @param exception authorization failure raised by AuthenticatedUserContext
     * @param request current servlet request
     * @return safe forbidden error response
     * @implNote Called by Spring MVC when an application service rejects a role.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(
            AccessDeniedException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.FORBIDDEN, "当前账号没有执行此操作的权限。", request);
    }

    /**
     * Maps request DTO validation failures to HTTP 400 with safe field messages.
     *
     * @param exception Bean Validation errors raised by Spring MVC
     * @param request current servlet request
     * @return bad-request response with joined field validation messages
     * @implNote Called by Spring MVC when @Valid request-body validation fails.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleBodyValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .distinct()
                .collect(Collectors.joining("；"));
        return build(HttpStatus.BAD_REQUEST,
                message.isBlank() ? "请求参数不合法。" : message, request);
    }

    /**
     * Maps method-parameter constraint violations to HTTP 400.
     *
     * @param exception constraint violations from controller parameters
     * @param request current servlet request
     * @return bad-request response
     * @implNote Called by Spring MVC method validation for query/path parameters.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(
            ConstraintViolationException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, "请求参数不合法，请检查输入内容。", request);
    }

    /**
     * Maps malformed JSON or unsupported request-body formats to HTTP 400.
     *
     * @param exception message conversion failure
     * @param request current servlet request
     * @return bad-request response
     * @implNote Called by Spring MVC when the request body cannot be deserialized.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, "请求内容格式不正确。", request);
    }

    /**
     * Maps business input validation failures to HTTP 400.
     *
     * @param exception application validation exception
     * @param request current servlet request
     * @return bad-request response
     * @implNote Called when an application service rejects an invalid business input.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, exception.getMessage(), request);
    }

    /**
     * Maps invalid business-state transitions to HTTP 409.
     *
     * @param exception state conflict raised by an application service
     * @param request current servlet request
     * @return conflict response
     * @implNote Called when a workflow or knowledge lifecycle transition is invalid.
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> handleIllegalState(
            IllegalStateException exception,
            HttpServletRequest request
    ) {
        return build(HttpStatus.CONFLICT, exception.getMessage(), request);
    }

    /**
     * Maps unexpected exceptions to a generic HTTP 500 response.
     *
     * @param exception unexpected application or infrastructure failure
     * @param request current servlet request
     * @return generic internal-server-error response without implementation details
     * @implNote Called by Spring MVC as the final exception handler. Full exception
     *           details are written to server logs for diagnosis.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(
            Exception exception,
            HttpServletRequest request
    ) {
        LOGGER.error("Unhandled API exception for path {}", request.getRequestURI(), exception);
        return build(HttpStatus.INTERNAL_SERVER_ERROR,
                "服务暂时无法完成请求，请稍后重试。", request);
    }

    /**
     * Creates the shared API error response.
     *
     * @param status HTTP status to return
     * @param message safe message intended for the caller
     * @param request current servlet request
     * @return response entity containing timestamp, status and request path
     * @implNote Called by every exception-handler method above.
     */
    private ResponseEntity<ApiError> build(
            HttpStatus status,
            String message,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(status).body(new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI()
        ));
    }

    /**
     * Formats one validation field error without exposing rejected values.
     *
     * @param error Spring field validation error
     * @return field name and safe validation message
     * @implNote Called by handleBodyValidation while building the 400 response.
     */
    private String formatFieldError(FieldError error) {
        return error.getField() + ": "
                + (error.getDefaultMessage() == null ? "输入值不合法。" : error.getDefaultMessage());
    }

    /**
     * Stable API error response body.
     *
     * @param timestamp server timestamp when the error was produced
     * @param status numeric HTTP status
     * @param error HTTP status label
     * @param message safe user-facing error message
     * @param path request path
     */
    public record ApiError(
            Instant timestamp,
            int status,
            String error,
            String message,
            String path
    ) {
    }
}
