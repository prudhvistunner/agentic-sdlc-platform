package com.example.shortener;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class RedirectService {

    public enum Status { FOUND, NOT_FOUND, EXPIRED }

    public record Resolution(Status status, String url) {
    }

    private final LinkCache cache;
    private final LinkRepository links;
    private final Clock clock;
    private final MeterRegistry metrics;

    public RedirectService(LinkCache cache, LinkRepository links, Clock clock, MeterRegistry metrics) {
        this.cache = cache;
        this.links = links;
        this.clock = clock;
        this.metrics = metrics;
    }

    public Resolution resolve(String code) {
        return cache.withKey(code, () -> resolveLocked(code));
    }

    private Resolution resolveLocked(String code) {
        LinkCache.CachedLink cached = cache.get(code);
        if (cached != null) {
            metrics.counter("shortener.cache", "result", "hit").increment();
        } else {
            metrics.counter("shortener.cache", "result", "miss").increment();
            Optional<Link> link = links.findByCode(code);
            if (link.isEmpty() || link.get().isDeleted()) {
                metrics.counter("shortener.redirects", "result", "not_found").increment();
                return new Resolution(Status.NOT_FOUND, null);
            }
            cached = new LinkCache.CachedLink(link.get().getUrl(), link.get().getExpiresAt());
            cache.put(code, cached);
        }
        if (cached.expiresAt() != null && !cached.expiresAt().isAfter(clock.instant())) {
            metrics.counter("shortener.redirects", "result", "expired").increment();
            return new Resolution(Status.EXPIRED, null);
        }
        metrics.counter("shortener.redirects", "result", "found").increment();
        return new Resolution(Status.FOUND, cached.url());
    }
}
