package com.example.shortener;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LinkCache {

    public record CachedLink(String url, Instant expiresAt) {
    }

    private final Cache<String, CachedLink> cache;
    private final Object[] locks = new Object[256];

    public <T> T withKey(String code, java.util.function.Supplier<T> operation) {
        synchronized (locks[Math.floorMod(code.hashCode(), locks.length)]) {
            return operation.get();
        }
    }

    public LinkCache(@Value("${app.cache.max-size:100000}") long maxSize,
                     @Value("${app.cache.ttl-seconds:300}") long ttlSeconds) {
        java.util.Arrays.setAll(locks, i -> new Object());
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .expireAfterWrite(Duration.ofSeconds(ttlSeconds))
                .build();
    }

    public CachedLink get(String code) {
        return cache.getIfPresent(code);
    }

    public void put(String code, CachedLink link) {
        cache.put(code, link);
    }

    public void evict(String code) {
        cache.invalidate(code);
    }
}
