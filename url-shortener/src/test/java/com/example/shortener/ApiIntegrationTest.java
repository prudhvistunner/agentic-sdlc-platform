package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired LinkRepository links;
    @Autowired LinkService linkService;
    @Autowired ClickRecorder recorder;
    @Autowired JdbcTemplate jdbc;

    private ListAppender<ILoggingEvent> auditEvents;
    private Logger auditLogger;

    @BeforeEach
    void attachAuditAppender() {
        auditLogger = (Logger) LoggerFactory.getLogger(AuditLogger.LOGGER_NAME);
        auditEvents = new ListAppender<>();
        auditEvents.start();
        auditLogger.addAppender(auditEvents);
    }

    @AfterEach
    void detachAuditAppender() {
        auditLogger.detachAppender(auditEvents);
    }

    private String create(String url) throws Exception {
        String body = mvc.perform(post("/api/links").with(httpBasic("admin", "test-password"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("code").asText();
    }

    @Test
    void createReturnsCodeAndShortUrl() throws Exception {
        mvc.perform(post("/api/links").with(httpBasic("admin", "test-password"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/x\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.matchesPattern("[0-9A-Za-z]{8}")))
                .andExpect(jsonPath("$.shortUrl").value(org.hamcrest.Matchers.startsWith("http://localhost:8081/")));
    }

    @Test
    void rejectsInvalidUrlsAndSchemes() throws Exception {
        for (String bad : List.of("not a url", "javascript:alert(1)", "file:///etc/passwd", "data:text/html,x", "ftp://example.com")) {
            mvc.perform(post("/api/links").with(httpBasic("admin", "test-password"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"" + bad + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("validation_error"));
        }
        mvc.perform(post("/api/links").with(httpBasic("admin", "test-password"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void managementRequiresValidCredentials() throws Exception {
        mvc.perform(post("/api/links").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links/AAAAAAAA").with(httpBasic("admin", "wrong")))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/links/AAAAAAAA")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links/AAAAAAAA/analytics")).andExpect(status().isUnauthorized());
        assertTrue(auditEvents.list.stream().anyMatch(e -> e.getFormattedMessage().contains("action=AUTH_FAILURE")));
    }

    @Test
    void redirectsKnownCodeAndHandlesUnknownAndExpired() throws Exception {
        String code = create("https://example.com/target");
        mvc.perform(get("/" + code))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/target"));
        mvc.perform(get("/ZZZZZZZZ")).andExpect(status().isNotFound());

        links.save(new Link("EXPIRED1", "https://example.com/old", Instant.now().minusSeconds(120),
                Instant.now().minusSeconds(60)));
        mvc.perform(get("/EXPIRED1"))
                .andExpect(status().isGone())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void deleteRemovesLinkAndIsAudited() throws Exception {
        String code = create("https://example.com/d");
        mvc.perform(get("/" + code)).andExpect(status().isFound());
        mvc.perform(delete("/api/links/" + code).with(httpBasic("admin", "test-password")))
                .andExpect(status().isNoContent());
        mvc.perform(get("/" + code)).andExpect(status().isNotFound());
        assertTrue(links.findByCode(code).orElseThrow().isDeleted());
        mvc.perform(get("/api/links/" + code).with(httpBasic("admin", "test-password")))
                .andExpect(status().isNotFound());

        List<String> messages = auditEvents.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertTrue(messages.stream().anyMatch(m -> m.contains("action=CREATE_LINK") && m.contains("code=" + code)));
        assertTrue(messages.stream().anyMatch(m -> m.contains("action=DELETE_LINK") && m.contains("actor=admin")));
        assertTrue(messages.stream().noneMatch(m -> m.contains("test-password")));
    }

    @Test
    void analyticsAreAggregatedWithoutPersonalIdentifiers() throws Exception {
        String code = create("https://example.com/a");
        mvc.perform(get("/" + code).header("User-Agent", "JUnit").header("X-Forwarded-For", "9.9.9.9"));
        mvc.perform(get("/" + code));
        recorder.flush();

        mvc.perform(get("/api/links/" + code + "/analytics").with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalClicks").value(2))
                .andExpect(jsonPath("$.daily.length()").value(1))
                .andExpect(jsonPath("$.daily[0].clicks").value(2))
                .andExpect(jsonPath("$.ip").doesNotExist())
                .andExpect(jsonPath("$.userAgent").doesNotExist());

        List<String> columns = jdbc.queryForList(
                "select lower(column_name) from information_schema.columns where lower(table_name) = 'daily_clicks'",
                String.class);
        assertTrue(columns.containsAll(List.of("code", "click_day", "click_count")));
        for (String c : columns) {
            assertTrue(!c.contains("ip") && !c.contains("agent") && !c.contains("user") && !c.contains("addr"), c);
        }
    }

    @Test
    void healthIsPublicAndMetricsNeedAuth() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics").with(httpBasic("admin", "test-password"))).andExpect(status().isOk());

        String code = create("https://example.com/m");
        mvc.perform(get("/" + code)).andExpect(status().isFound());
        mvc.perform(get("/actuator/metrics/shortener.redirects").with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk());
        mvc.perform(get("/actuator/metrics/shortener.clicks.queue.depth").with(httpBasic("admin", "test-password")))
                .andExpect(status().isOk());
    }

    @Test
    void concurrentCreationYieldsUniqueCodes() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            futures.add(pool.submit(() -> linkService.create("https://example.com/c", null).getCode()));
        }
        Set<String> codes = Collections.newSetFromMap(new ConcurrentHashMap<>());
        for (Future<String> f : futures) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertEquals(100, codes.size());
    }
}
