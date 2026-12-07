package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ratelimit",
        "app.rate-limit.redirect-capacity=2",
        "app.rate-limit.redirect-refill-per-second=0.001",
        "app.rate-limit.management-capacity=2",
        "app.rate-limit.management-refill-per-second=0.001"
})
@AutoConfigureMockMvc
class RateLimitIntegrationTest {

    @Autowired MockMvc mvc;

    @Test
    void redirectPathReturns429AfterBurst() throws Exception {
        mvc.perform(get("/NOPENOPE")).andExpect(status().isNotFound());
        mvc.perform(get("/NOPENOPE")).andExpect(status().isNotFound());
        mvc.perform(get("/NOPENOPE"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void managementPathIsLimitedIndependentlyEvenWhenUnauthenticated() throws Exception {
        int last = 0;
        for (int i = 0; i < 3; i++) {
            last = mvc.perform(get("/api/links/AAAAAAAA")).andReturn().getResponse().getStatus();
        }
        assertEquals(429, last);
    }
}
