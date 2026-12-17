package com.manzilflow.config.ratelimit;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-IP request limit for the public sign-in and tracking endpoints, so codes and passwords
 * cannot be guessed at speed and SMS or email cannot be spammed. Counts reset every minute.
 * Kept in memory, which is enough for a single instance.
 */
@Component
@Order(-200)
public class RateLimitFilter extends OncePerRequestFilter {

    private record Window(long minute, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final boolean enabled;
    private final int authPerMinute;
    private final int trackingPerMinute;

    public RateLimitFilter(@Value("${app.rate-limit.enabled:false}") boolean enabled,
                           @Value("${app.rate-limit.auth-per-minute:20}") int authPerMinute,
                           @Value("${app.rate-limit.tracking-per-minute:60}") int trackingPerMinute) {
        this.enabled = enabled;
        this.authPerMinute = authPerMinute;
        this.trackingPerMinute = trackingPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || "OPTIONS".equals(request.getMethod()) || limitFor(request.getRequestURI()) == 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        int limit = limitFor(uri);
        String group = uri.contains("/tracking") ? "tracking" : "auth";
        String key = group + "|" + request.getRemoteAddr();
        long minute = System.currentTimeMillis() / 60_000;
        Window window = windows.merge(key, new Window(minute, 1),
                (old, fresh) -> old.minute() == minute ? new Window(minute, old.count() + 1) : fresh);
        if (windows.size() > 20_000) {
            windows.entrySet().removeIf(entry -> entry.getValue().minute() < minute);
        }
        if (window.count() > limit) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many requests. Please wait a minute and try again.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private int limitFor(String uri) {
        if (uri.startsWith("/api/v1/auth/") || uri.startsWith("/api/v1/customer/auth/")
                || uri.startsWith("/api/v1/platform/auth/") || uri.startsWith("/api/v1/go/driver-apply/")) {
            return authPerMinute;
        }
        if (uri.startsWith("/api/v1/tracking/")) {
            return trackingPerMinute;
        }
        return 0;
    }
}
