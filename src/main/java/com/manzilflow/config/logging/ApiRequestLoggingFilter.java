package com.manzilflow.config.logging;

import java.io.IOException;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

public class ApiRequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(ApiRequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        long startNanos = System.nanoTime();
        MDC.put("requestId", requestId);
        response.setHeader("X-Request-Id", requestId);
        String actorRoles = getActorRoles();
        boolean failed = false;

        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            failed = true;
            logger.error("event=api.request.failed requestId={} method={} route={} status={} "
                            + "durationMs={} actorRoles={}",
                    requestId, request.getMethod(), getRoute(request), 500,
                    elapsedMillis(startNanos), actorRoles, exception);
            throw exception;
        } finally {
            if (!failed) {
                int status = response.getStatus();
                String message = "event=api.request.completed requestId={} method={} route={} "
                        + "status={} durationMs={} actorRoles={}";
                Object[] arguments = {
                        requestId, request.getMethod(), getRoute(request), status,
                        elapsedMillis(startNanos), actorRoles
                };
                if (status >= 500) {
                    logger.error(message, arguments);
                } else if (status >= 400) {
                    logger.warn(message, arguments);
                } else {
                    logger.info(message, arguments);
                }
            }
            MDC.remove("requestId");
        }
    }

    private String getRoute(HttpServletRequest request) {
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return route == null ? "unmatched" : route.toString();
    }

    private String getActorRoles() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return "anonymous";
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .sorted()
                .collect(Collectors.joining(","));
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
