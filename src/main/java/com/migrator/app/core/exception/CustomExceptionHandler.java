package com.migrator.app.core.exception;

import com.migrator.app.core.base.controller.BaseController;
import com.migrator.app.core.config.CustomMessageSource;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.GlobalApiRes;
import com.migrator.app.core.enums.Message;
import com.migrator.app.core.enums.ViolationType;
import com.migrator.app.core.utils.common.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.PropertyValueException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.DataException;
import org.hibernate.exception.GenericJDBCException;
import org.hibernate.query.SyntaxException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Single global exception handler - ported from the reference shared-library with the R2
 * fix already applied: the catch-all returns 500 (not 400), and the DataIntegrityViolation
 * handler guards against a null cause instead of NPE-ing (BACKEND_PROJECT_PATTERN.md §21.2, §30 R2).
 */
@Slf4j
@RestControllerAdvice
public class CustomExceptionHandler extends BaseController {
    private final CustomMessageSource messageSource;

    public CustomExceptionHandler(CustomMessageSource messageSource) {
        super(messageSource);
        this.messageSource = messageSource;
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<GlobalApiRes<?>> appExceptionHandler(AppException e) {
        String message = Objects.nonNull(e.getMessageCode()) ?
                messageSource.get(String.valueOf(e.getMessageCode().getCode()), e.getArgs()) : e.getMessage();
        log.error(message, e);
        HttpStatus httpStatus = HttpStatus.valueOf(e.getStatus());
        return ResponseEntity.status(httpStatus).body(errorResponse(message, httpStatus));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<GlobalApiRes<?>> apiExceptionHandler(ApiException e) {
        HttpStatus httpStatus = e.getStatus();
        log.error(e.getMessage(), e);
        return ResponseEntity.status(httpStatus).body(errorResponse(e.getMessage(), httpStatus));
    }

    /**
     * Raised by Spring method security when a {@code @PreAuthorize} expression denies. It is a
     * different class from this application's own AccessDeniedException, and without this handler
     * it would fall through to the catch-all below and be reported as a 500.
     */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<GlobalApiRes<?>> handleSpringAccessDenied(
            org.springframework.security.access.AccessDeniedException e) {
        HttpStatus httpStatus = HttpStatus.FORBIDDEN;
        log.warn("Access denied: {}", e.getMessage());
        // Deliberately generic: the expression that failed would tell a caller which module/action
        // exists and that they lack it.
        return ResponseEntity.status(httpStatus)
                .body(errorResponse(messageSource.get(Message.ACCESS_DENIED.getCode()), httpStatus));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<GlobalApiRes<?>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        log.error(e.getMessage(), e);
        return handle(e.getBindingResult().getAllErrors());
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<GlobalApiRes<?>> handleBindException(BindException e) {
        log.error(e.getMessage(), e);
        return handle(e.getBindingResult().getAllErrors());
    }

    private ResponseEntity<GlobalApiRes<?>> handle(List<ObjectError> errors) {
        HttpStatus httpStatus = HttpStatus.BAD_REQUEST;
        String message = errors.stream()
                .map(error -> {
                    FieldError fieldError = (FieldError) error;
                    return switch (Objects.requireNonNull(fieldError.getCode())) {
                        case GlobalAppConstants.NOT_NULL, GlobalAppConstants.NOT_EMPTY, GlobalAppConstants.NOT_BLANK ->
                                messageSource.get(Message.REQUIRED.getCode(), StringUtils.toTitleSpaced(fieldError.getField()));
                        default ->
                                messageSource.get(Message.INVALID.getCode(), StringUtils.toTitleSpaced(fieldError.getField()));
                    };
                }).collect(Collectors.joining(","));
        return ResponseEntity.status(httpStatus).body(errorResponse(message, httpStatus));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<GlobalApiRes<?>> handleGlobalException(Exception e) {
        HttpStatus httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;
        log.error(e.getMessage(), e);
        return ResponseEntity.status(httpStatus)
                .body(errorResponse(messageSource.get(Message.INTERNAL_SERVER_ERROR.getCode()), httpStatus));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<GlobalApiRes<?>> handleMissingHeaders(MissingRequestHeaderException e) {
        HttpStatus httpStatus = HttpStatus.BAD_REQUEST;
        log.error(e.getMessage(), e);
        return ResponseEntity.status(httpStatus).body(errorResponse(e.getMessage(), httpStatus));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<GlobalApiRes<?>> handleConstraintViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex.getCause();
        String message;
        String constraintName;
        HttpStatus httpStatus = HttpStatus.BAD_REQUEST;
        log.error(ex.getMessage(), ex);
        if (cause == null) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse(messageSource.get(Message.INTERNAL_SERVER_ERROR.getCode()), HttpStatus.INTERNAL_SERVER_ERROR));
        }
        switch (cause) {
            case ConstraintViolationException cve -> {
                constraintName = cve.getConstraintName();
                String sqlState = cve.getSQLException().getSQLState();
                Message messageCode = switch (ViolationType.fromCode(sqlState)) {
                    case UNIQUE_VIOLATION -> Message.UNIQUE_VIOLATION;
                    case FOREIGN_KEY_VIOLATION -> Message.FOREIGN_KEY_VIOLATION;
                    case NOT_NULL_VIOLATION -> Message.NOT_NULL_VIOLATION;
                    default -> Message.CONSTRAINT_VIOLATION;
                };
                message = messageSource.get(messageCode.getCode(), constraintName);
            }
            case DataException de -> {
                log.error(de.getMessage());
                String sqlState = de.getSQLException().getSQLState();
                Message messageCode = switch (ViolationType.fromCode(sqlState)) {
                    case VALUE_LENGTH_VIOLATION -> Message.LENGTH_VIOLATION;
                    case VALUE_RANGE_VIOLATION -> Message.RANGE_VIOLATION;
                    case DATA_FORMAT -> Message.DATA_FORMAT_VIOLATION;
                    case DATE_FORMAT -> Message.DATE_TIME_FORMAT_VIOLATION;
                    default -> Message.DATA_EXCEPTION;
                };
                message = messageSource.get(messageCode.getCode());
            }
            case PropertyValueException pe -> {
                log.error(pe.getMessage());
                message = messageSource.get(Message.PROPERTY_EXCEPTION.getCode());
            }
            case GenericJDBCException dbx -> {
                log.error(dbx.getMessage());
                httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;
                message = messageSource.get(Message.INTERNAL_SERVER_ERROR.getCode());
            }
            case SyntaxException se -> {
                log.error(se.getMessage());
                httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;
                message = messageSource.get(Message.INTERNAL_SERVER_ERROR.getCode());
            }
            default -> {
                log.error(cause.getMessage());
                httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;
                message = messageSource.get(Message.INTERNAL_SERVER_ERROR.getCode());
            }
        }
        return ResponseEntity.status(httpStatus).body(errorResponse(message, httpStatus));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<GlobalApiRes<?>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.error(ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(errorResponse(ex.getMessage(), HttpStatus.METHOD_NOT_ALLOWED));
    }
}
