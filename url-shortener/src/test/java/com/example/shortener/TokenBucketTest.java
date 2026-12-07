package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class TokenBucketTest {

    @Test
    void limitsAndRefills() {
        AtomicLong now = new AtomicLong();
        TokenBucket bucket = new TokenBucket(2, 1, now::get);
        assertEquals(0, bucket.tryConsume());
        assertEquals(0, bucket.tryConsume());
        assertTrue(bucket.tryConsume() >= 1);
        now.addAndGet(1_000_000_000L);
        assertEquals(0, bucket.tryConsume());
        assertTrue(bucket.tryConsume() >= 1);
    }
}
