package com.example.shortener;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Per-client token bucket. Client key is the socket address; forwarding headers are deliberately ignored. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitFilter extends OncePerRequestFilter {

    private final Cache<String, TokenBucket> buckets;
    private final double redirectCapacity;
    private final double redirectRefill;
    private final double mgmtCapacity;
    private final double mgmtRefill;

    public RateLimitFilter(@Value("${app.rate-limit.max-keys:100000}") long maxKeys,
                           @Value("${app.rate-limit.redirect-capacity:200}") double redirectCapacity,
                           @Value("${app.rate-limit.redirect-refill-per-second:150}") double redirectRefill,
                           @Value("${app.rate-limit.management-capacity:30}") double mgmtCapacity,
                           @Value("${app.rate-limit.management-refill-per-second:10}") double mgmtRefill) {
        this.buckets = Caffeine.newBuilder().maximumSize(maxKeys).expireAfterAccess(Duration.ofMinutes(10)).build();
        this.redirectCapacity = redirectCapacity;
        this.redirectRefill = redirectRefill;
        this.mgmtCapacity = mgmtCapacity;
        this.mgmtRefill = mgmtRefill;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path.startsWith("/actuator/health")) {
            chain.doFilter(request, response);
            return;
        }
        boolean management = path.startsWith("/api/") || path.startsWith("/actuator");
        String key = (management ? "m:" : "r:") + request.getRemoteAddr();
        TokenBucket bucket = buckets.get(key, k -> management
                ? new TokenBucket(mgmtCapacity, mgmtRefill, System::nanoTime)
                : new TokenBucket(redirectCapacity, redirectRefill, System::nanoTime));
        long wait = bucket.tryConsume();
        if (wait > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(wait));
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"rate_limited\",\"message\":\"Too many requests\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
