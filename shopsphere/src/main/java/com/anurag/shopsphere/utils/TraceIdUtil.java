package com.anurag.shopsphere.utils;

import org.slf4j.MDC;

import java.util.UUID;

public final class TraceIdUtil {

    public static final String TRACE_ID_MDC_KEY = "traceId";

    private TraceIdUtil() {
    }


    public static String resolve() {
        String traceId = MDC.get(TRACE_ID_MDC_KEY);
        return (traceId != null && !traceId.isBlank()) ? traceId : UUID.randomUUID().toString();
    }
}
