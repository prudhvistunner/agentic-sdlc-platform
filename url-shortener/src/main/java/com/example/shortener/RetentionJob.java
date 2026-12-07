package com.example.shortener;

import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final ClickRepository clicks;
    private final Clock clock;
    private final int clickDays;

    public RetentionJob(ClickRepository clicks, Clock clock,
                        @Value("${app.retention.click-days:365}") int clickDays) {
        this.clicks = clicks;
        this.clock = clock;
        this.clickDays = clickDays;
    }

    @Scheduled(cron = "${app.retention.cron:0 30 3 * * *}")
    public void run() {
        int c = clicks.deleteOlderThan(LocalDate.now(clock).minusDays(clickDays));
        log.info("retention removed {} daily counters; link tombstones retained", c);
    }
}
