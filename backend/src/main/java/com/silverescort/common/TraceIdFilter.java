package com.silverescort.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    private static final String MDC_TRACE_KEY = "traceId";
    private static final ThreadLocal<String> TRACE_HOLDER = new ThreadLocal<>();
    private static final ThreadLocal<String> CLIENT_IP_HOLDER = new ThreadLocal<>();

    public static String currentTraceId() {
        String id = TRACE_HOLDER.get();
        return id != null ? id : "";
    }

    public static String currentClientIp() {
        String ip = CLIENT_IP_HOLDER.get();
        return ip != null ? ip : "";
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String incoming = request.getHeader(TRACE_ID_HEADER);
        String traceId = sanitizeTraceId(incoming);
        String clientIp = extractClientIp(request);
        TRACE_HOLDER.set(traceId);
        CLIENT_IP_HOLDER.set(clientIp);
        MDC.put(MDC_TRACE_KEY, traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            TRACE_HOLDER.remove();
            CLIENT_IP_HOLDER.remove();
            MDC.remove(MDC_TRACE_KEY);
        }
    }

    private String sanitizeTraceId(String incoming) {
        if (incoming == null || incoming.isBlank()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        String cleaned = incoming.trim().replaceAll("[^a-zA-Z0-9_-]", "");
        if (cleaned.isEmpty()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = comma > 0 ? forwarded.substring(0, comma) : forwarded;
            return first.trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null ? remoteAddr : "";
    }
}
