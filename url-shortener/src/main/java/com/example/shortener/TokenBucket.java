package com.example.shortener;

import java.util.function.LongSupplier;

public class TokenBucket {

    private final double capacity;
    private final double refillPerSecond;
    private final LongSupplier nanoClock;
    private double tokens;
    private long lastNanos;

    public TokenBucket(double capacity, double refillPerSecond, LongSupplier nanoClock) {
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
        this.nanoClock = nanoClock;
        this.tokens = capacity;
        this.lastNanos = nanoClock.getAsLong();
    }

    /** Returns 0 when a token was consumed, otherwise the suggested wait in whole seconds (at least 1). */
    public synchronized long tryConsume() {
        long now = nanoClock.getAsLong();
        tokens = Math.min(capacity, tokens + (now - lastNanos) / 1_000_000_000.0 * refillPerSecond);
        lastNanos = now;
        if (tokens >= 1.0) {
            tokens -= 1.0;
            return 0;
        }
        if (refillPerSecond <= 0) {
            return 3600;
        }
        return Math.min(3600, Math.max(1, (long) Math.ceil((1.0 - tokens) / refillPerSecond)));
    }
}
