package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class UrlValidatorTest {

    private final UrlValidator validator = new UrlValidator();

    @ParameterizedTest
    @ValueSource(strings = {"http://example.com", "https://example.com/a/b?x=1#f", "HTTPS://example.com:8443/"})
    void acceptsHttpAndHttps(String url) {
        assertDoesNotThrow(() -> validator.validate(url));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "javascript:alert(1)", "file:///etc/passwd", "data:text/html,hi",
            "ftp://example.com/x", "http://", "https:///path", "example.com", "http://exa mple.com",
            "http://user:pw@example.com/", "//example.com"})
    void rejectsInvalid(String url) {
        assertThrows(InvalidRequestException.class, () -> validator.validate(url));
    }

    @Test
    void rejectsTooLong() {
        String url = "https://example.com/" + "a".repeat(UrlValidator.MAX_LENGTH);
        assertThrows(InvalidRequestException.class, () -> validator.validate(url));
    }
}
