package com.example.shortener;

import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class LinkService {

    private final LinkRepository links;
    private final ShortCodeGenerator generator;
    private final UrlValidator validator;
    private final LinkCache cache;
    private final Clock clock;
    private final int maxAttempts;

    public LinkService(LinkRepository links, ShortCodeGenerator generator,
                       UrlValidator validator, LinkCache cache, Clock clock,
                       @Value("${app.code.max-attempts:5}") int maxAttempts) {
        this.links = links;
        this.generator = generator;
        this.validator = validator;
        this.cache = cache;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
    }

    public Link create(String url, Instant expiresAt) {
        validator.validate(url);
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new InvalidRequestException("expiresAt must be in the future");
        }
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            String code = generator.generate();
            if (links.existsByCode(code)) {
                continue;
            }
            try {
                return links.saveAndFlush(new Link(code, url, now, expiresAt));
            } catch (DataIntegrityViolationException e) {
                // lost a race on the unique index; retry with a new code
            }
        }
        throw new CodeGenerationException("could not allocate a unique short code");
    }

    public Link get(String code) {
        return links.findByCode(code).filter(link -> !link.isDeleted()).orElseThrow(() -> new NotFoundException("unknown code"));
    }

    public void delete(String code) {
        cache.withKey(code, () -> {
            Link link = get(code);
            link.markDeleted();
            links.saveAndFlush(link);
            cache.evict(code);
            return null;
        });
    }
}
