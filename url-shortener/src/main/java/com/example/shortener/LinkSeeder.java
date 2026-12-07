package com.example.shortener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Load-test helper, active only with the 'seed' profile. Intended for a fresh database. */
@Component
@Profile("seed")
public class LinkSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LinkSeeder.class);

    private final LinkRepository links;
    private final ShortCodeGenerator generator;
    private final Clock clock;
    private final int count;
    private final String codesFile;

    public LinkSeeder(LinkRepository links, ShortCodeGenerator generator, Clock clock,
                      @Value("${app.seed.count:100000}") int count,
                      @Value("${app.seed.codes-file:target/seed-codes.txt}") String codesFile) {
        this.links = links;
        this.generator = generator;
        this.clock = clock;
        this.count = count;
        this.codesFile = codesFile;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        Set<String> codes = new HashSet<>();
        List<Link> batch = new ArrayList<>();
        while (codes.size() < count) {
            String code = generator.generate();
            if (!codes.add(code)) {
                continue;
            }
            batch.add(new Link(code, "https://example.com/page/" + codes.size(), clock.instant(), null));
            if (batch.size() == 1000) {
                links.saveAll(batch);
                batch.clear();
            }
        }
        links.saveAll(batch);
        Path file = Path.of(codesFile);
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.write(file, new ArrayList<>(codes));
        log.info("seeded {} links; codes written to {}", codes.size(), file);
    }
}
