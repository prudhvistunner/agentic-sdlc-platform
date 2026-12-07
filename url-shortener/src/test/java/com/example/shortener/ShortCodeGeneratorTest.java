package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShortCodeGeneratorTest {

    static class CountingRandom extends SecureRandom {
        int calls;

        @Override
        public int nextInt(int bound) {
            calls++;
            return super.nextInt(bound);
        }
    }

    @Test
    void usesSecureRandomAndProducesBase62OfLengthEight() {
        CountingRandom random = new CountingRandom();
        ShortCodeGenerator generator = new ShortCodeGenerator(random);
        for (int i = 0; i < 200; i++) {
            String code = generator.generate();
            assertEquals(8, code.length());
            assertTrue(code.matches("[0-9A-Za-z]{8}"));
        }
        assertEquals(200 * 8, random.calls);
    }

    @Test
    void codesAreDistinctInPractice() {
        ShortCodeGenerator generator = new ShortCodeGenerator(new SecureRandom());
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 5000; i++) {
            seen.add(generator.generate());
        }
        assertEquals(5000, seen.size());
    }
}
