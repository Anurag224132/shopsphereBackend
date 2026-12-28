package com.anurag.shopsphere.exceptions;

import com.anurag.shopsphere.enums.ErrorCode;
import com.anurag.shopsphere.utils.ApiError;
import com.anurag.shopsphere.utils.ErrorDetail;
import com.anurag.shopsphere.utils.TraceIdUtil;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiError> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        String traceId = TraceIdUtil.resolve();

        ApiError body = ApiError.of(errorCode, exception.getMessage(), traceId);
        return ResponseEntity
                .status(errorCode.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationException(MethodArgumentNotValidException exception) {
        String traceId = TraceIdUtil.resolve();
        List<ErrorDetail> errors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();

        ApiError body = ApiError.validationError(
                ErrorCode.VALIDATION_ERROR,
                ErrorCode.VALIDATION_ERROR.getDefaultDetail(),
                traceId,
                errors
        );

        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException exception) {
        String traceId = TraceIdUtil.resolve();
        List<ErrorDetail> errors = exception.getConstraintViolations()
                .stream()
                .map(violation -> new ErrorDetail(
                        violation.getPropertyPath().toString(),
                        violation.getMessage()
                ))
                .toList();

        ApiError body = ApiError.validationError(
                ErrorCode.VALIDATION_ERROR,
                ErrorCode.VALIDATION_ERROR.getDefaultDetail(),
                traceId,
                errors
        );

        return ResponseEntity
                .status(ErrorCode.VALIDATION_ERROR.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleInvalidJson(HttpMessageNotReadableException exception) {
        String traceId = TraceIdUtil.resolve();

        ApiError body = ApiError.of(
                ErrorCode.INVALID_REQUEST,
                "Invalid or malformed JSON request body.",
                traceId
        );

        return ResponseEntity
                .status(ErrorCode.INVALID_REQUEST.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        String traceId = TraceIdUtil.resolve();
        String detail = "Invalid value for parameter '" + exception.getName() + "'.";

        ApiError body = ApiError.of(ErrorCode.INVALID_REQUEST, detail, traceId);
        return ResponseEntity
                .status(ErrorCode.INVALID_REQUEST.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneralException(Exception exception) {
        String traceId = TraceIdUtil.resolve();
        log.error("Unexpected application error [traceId={}]", traceId, exception);

        ApiError body = ApiError.of(
                ErrorCode.INTERNAL_SERVER_ERROR,
                ErrorCode.INTERNAL_SERVER_ERROR.getDefaultDetail(),
                traceId
        );

        return ResponseEntity
                .status(ErrorCode.INTERNAL_SERVER_ERROR.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    @ExceptionHandler(EmailSendingException.class)
    public ResponseEntity<ApiError> handleEmailSendingException(EmailSendingException exception) {
        String traceId = TraceIdUtil.resolve();
        log.error("Email delivery failed [traceId={}]: {}", traceId, exception.getMessage(), exception);

        ApiError body = ApiError.of(
                ErrorCode.EMAIL_DELIVERY_FAILED,
                ErrorCode.EMAIL_DELIVERY_FAILED.getDefaultDetail(),
                traceId

        );

        return ResponseEntity
                .status(ErrorCode.EMAIL_DELIVERY_FAILED.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }
}
