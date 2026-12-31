package com.example.seckill.common;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;

/**
 * 请求入口初始化 traceId，并透传网关传入的 X-Trace-Id
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            String upstream = httpRequest.getHeader("X-Trace-Id");
            if (upstream != null && !upstream.trim().isEmpty()) {
                org.slf4j.MDC.put("traceId", upstream.trim());
            }
            TraceContext.init();
            chain.doFilter(request, response);
        } finally {
            TraceContext.clear();
        }
    }
}
