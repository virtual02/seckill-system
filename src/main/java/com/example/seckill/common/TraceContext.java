package com.example.seckill.common;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * 链路追踪上下文：基于 MDC 透传 traceId，便于日志检索与问题定位
 */
public final class TraceContext {
    private static final String TRACE_ID = "traceId";

    private TraceContext() {
    }

    public static String init() {
        String traceId = MDC.get(TRACE_ID);
        if (traceId == null) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            MDC.put(TRACE_ID, traceId);
        }
        return traceId;
    }

    public static String getTraceId() {
        return MDC.get(TRACE_ID);
    }

    public static void clear() {
        MDC.remove(TRACE_ID);
    }
}
