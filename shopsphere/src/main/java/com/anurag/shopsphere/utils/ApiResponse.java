package com.anurag.shopsphere.utils;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Standard success response envelope (paired with RFC 7807 ApiError for errors).
 * Omit this wrapper for 204 No Content responses.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        T data,
        String message,
        String traceId,
        Instant timestamp
) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(data, null, TraceIdUtil.resolve(), Instant.now());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(data, message, TraceIdUtil.resolve(), Instant.now());
    }

    public static ApiResponse<Void> message(String message) {
        return new ApiResponse<>(null, message, TraceIdUtil.resolve(), Instant.now());
    }
}
