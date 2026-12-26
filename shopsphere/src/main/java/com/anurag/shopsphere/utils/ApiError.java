package com.anurag.shopsphere.utils;

import com.anurag.shopsphere.enums.ErrorCode;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.net.URI;
import java.time.Instant;
import java.util.List;

/**
 * RFC 7807-style error response matching docs/1.Spec/design.md §10.1.
 * Paired with ApiResponse for success responses (204 No Content stays empty).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        URI type,
        String title,
        int status,
        String code,
        String detail,
        String traceId,
        Instant timestamp,
        List<ErrorDetail> errors
) {

    public static ApiError of(ErrorCode errorCode, String detail, String traceId) {
        return new ApiError(
                errorCode.getTypeUri(),
                errorCode.getTitle(),
                errorCode.getStatus().value(),
                errorCode.getCode(),
                detail,
                traceId,
                Instant.now(),
                null
        );
    }

    public static ApiError validationError(
            ErrorCode errorCode,
            String detail,
            String traceId,
            List<ErrorDetail> errors
    ) {
        return new ApiError(
                errorCode.getTypeUri(),
                errorCode.getTitle(),
                errorCode.getStatus().value(),
                errorCode.getCode(),
                detail,
                traceId,
                Instant.now(),
                errors
        );
    }
}
