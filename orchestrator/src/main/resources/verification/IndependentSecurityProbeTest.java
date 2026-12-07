package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:independentsecurity", "app.security.username=probe-user", "app.security.password=probe-only-password", "app.rate-limit.redirect-capacity=2", "app.rate-limit.redirect-refill-per-second=0.001", "app.rate-limit.management-capacity=1000", "app.rate-limit.management-refill-per-second=1000"})
@AutoConfigureMockMvc
class IndependentSecurityProbeTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired LinkRepository links;

    @Test void unauthenticatedManagementDenied() throws Exception {
        mvc.perform(post("/api/links").contentType("application/json").content("{\"url\":\"https://example.com\"}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links/AAAAAAAA").with(httpBasic("probe-user","incorrect"))).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/links/AAAAAAAA")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links/AAAAAAAA/analytics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }
    @Test void invalidDestinationsCannotPersist() throws Exception {
        long count=links.count();
        for(String value:List.of("JaVaScRiPt:alert(1)","https://user:pass@example.com", "https://example.com/"+"x".repeat(2048), "https://example.com/\r\nLocation: https://example.org", "//example.com", "file:///tmp/test")) {
            mvc.perform(post("/api/links").with(httpBasic("probe-user","probe-only-password")).contentType("application/json").content(mapper.writeValueAsString(Map.of("url",value))))
                .andExpect(status().isBadRequest());
        }
        assertEquals(count,links.count());
    }
    @Test void expiredLinkCannotRedirect() throws Exception {
        links.save(new Link("PROBE410", "https://example.com",Instant.now().minusSeconds(120),Instant.now().minusSeconds(60)));
        mvc.perform(get("/PROBE410").with(r->{r.setRemoteAddr("192.0.2.10");return r;})).andExpect(status().isGone()).andExpect(header().doesNotExist("Location"));
    }
    @Test void forwardedAddressCannotBypassLimiter() throws Exception {
        for(int i=0;i<3;i++) {
            var result=mvc.perform(get("/NOPENOPE").header("X-Forwarded-For","198.51.100."+(i+1)).with(r->{r.setRemoteAddr("192.0.2.11");return r;}));
            if(i<2)result.andExpect(status().isNotFound());else result.andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        }
    }
    @Test void healthPublicButSensitiveEndpointDenied() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }
}
