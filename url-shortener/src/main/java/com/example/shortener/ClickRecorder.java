package com.example.shortener;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ClickRecorder {

    private static final Logger log = LoggerFactory.getLogger(ClickRecorder.class);
    private static final int MAX_BATCH = 50_000;

    private record Click(String code, LocalDate day) {}
    private final BlockingQueue<Click> queue;
    private final ClickRepository clicks;
    private final Clock clock;
    private final MeterRegistry metrics;

    public ClickRecorder(ClickRepository clicks, Clock clock, MeterRegistry metrics,
                         @Value("${app.clicks.queue-capacity:100000}") int capacity) {
        this.clicks = clicks;
        this.clock = clock;
        this.metrics = metrics;
        this.queue = new ArrayBlockingQueue<>(capacity);
        Gauge.builder("shortener.clicks.queue.depth", queue, BlockingQueue::size).register(metrics);
    }

    /** Only the short code is buffered; clicks are dropped (and counted) if the queue is full. */
    public void record(String code) {
        if (!queue.offer(new Click(code, LocalDate.now(clock)))) {
            metrics.counter("shortener.clicks.dropped").increment();
        }
    }

    @Scheduled(fixedDelayString = "${app.clicks.flush-interval-ms:1000}",
            initialDelayString = "${app.clicks.flush-interval-ms:1000}")
    @PreDestroy
    public synchronized void flush() {
        List<Click> batch = new ArrayList<>();
        queue.drainTo(batch, MAX_BATCH);
        if (batch.isEmpty()) {
            return;
        }
        Map<Click, Long> counts = batch.stream()
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        counts.forEach((event, n) -> {
            String code = event.code();
            LocalDate day = event.day();
            try {
                if (clicks.increment(code, day, n) == 0) {
                    try {
                        clicks.save(new DailyClick(code, day, n));
                    } catch (DataIntegrityViolationException e) {
                        if (clicks.increment(code, day, n) == 0) throw e;
                    }
                }
            } catch (RuntimeException e) {
                metrics.counter("shortener.clicks.dropped").increment(n);
                log.warn("click flush failed: {}", e.getClass().getSimpleName());
            }
        });
    }
}
