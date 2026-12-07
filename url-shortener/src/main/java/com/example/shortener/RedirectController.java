package com.example.shortener;

import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RedirectController {

    private final RedirectService service;
    private final ClickRecorder recorder;

    public RedirectController(RedirectService service, ClickRecorder recorder) {
        this.service = service;
        this.recorder = recorder;
    }

    @GetMapping("/{code:[0-9A-Za-z]{8}}")
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        RedirectService.Resolution r = service.resolve(code);
        switch (r.status()) {
            case FOUND:
                recorder.record(code);
                return ResponseEntity.status(HttpStatus.FOUND)
                        .location(URI.create(r.url()))
                        .header(HttpHeaders.CACHE_CONTROL, "no-store")
                        .build();
            case EXPIRED:
                return ResponseEntity.status(HttpStatus.GONE).build();
            default:
                return ResponseEntity.notFound().build();
        }
    }
}
