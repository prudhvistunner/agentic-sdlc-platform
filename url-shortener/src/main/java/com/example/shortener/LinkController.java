package com.example.shortener;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/links")
public class LinkController {

    public record CreateLinkRequest(@NotBlank String url, Instant expiresAt) {
    }

    public record CreateLinkResponse(String code, String shortUrl, Instant expiresAt) {
    }

    public record LinkResponse(String code, String url, Instant createdAt, Instant expiresAt, boolean expired) {
    }

    public record DailyCount(String date, long clicks) {
    }

    public record AnalyticsResponse(String code, long totalClicks, List<DailyCount> daily) {
    }

    private final LinkService service;
    private final ClickRepository clicks;
    private final AuditLogger audit;
    private final String baseUrl;
    private final java.time.Clock clock;

    public LinkController(LinkService service, ClickRepository clicks, AuditLogger audit, java.time.Clock clock,
                          @Value("${app.base-url:http://localhost:8081}") String baseUrl) {
        this.service = service;
        this.clicks = clicks;
        this.audit = audit;
        this.clock = clock;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @PostMapping
    public ResponseEntity<CreateLinkResponse> create(@Valid @RequestBody CreateLinkRequest request) {
        Link link = service.create(request.url(), request.expiresAt());
        audit.record("CREATE_LINK", link.getCode(), "SUCCESS");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new CreateLinkResponse(link.getCode(), baseUrl + "/" + link.getCode(), link.getExpiresAt()));
    }

    @GetMapping("/{code}")
    public LinkResponse get(@PathVariable String code) {
        Link link = service.get(code);
        boolean expired = link.getExpiresAt() != null && !link.getExpiresAt().isAfter(clock.instant());
        return new LinkResponse(link.getCode(), link.getUrl(), link.getCreatedAt(), link.getExpiresAt(), expired);
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        try {
            service.delete(code);
        } catch (NotFoundException e) {
            audit.record("DELETE_LINK", code, "NOT_FOUND");
            throw e;
        }
        audit.record("DELETE_LINK", code, "SUCCESS");
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{code}/analytics")
    public AnalyticsResponse analytics(@PathVariable String code) {
        service.get(code);
        List<DailyCount> daily = clicks.findByCodeOrderByClickDay(code).stream()
                .map(d -> new DailyCount(d.getClickDay().toString(), d.getClicks()))
                .toList();
        long total = daily.stream().mapToLong(DailyCount::clicks).sum();
        return new AnalyticsResponse(code, total, daily);
    }
}
