package com.example.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class LinkServiceTest {

    private LinkRepository links;
    private ShortCodeGenerator generator;
    private LinkService service;

    @BeforeEach
    void setUp() {
        links = mock(LinkRepository.class);
        generator = mock(ShortCodeGenerator.class);
        Clock clock = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);
        service = new LinkService(links, generator, new UrlValidator(),
                new LinkCache(10, 60), clock, 3);
        when(links.saveAndFlush(any(Link.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void retriesAfterCollisionThenSucceeds() {
        when(generator.generate()).thenReturn("AAAAAAAA", "BBBBBBBB");
        when(links.existsByCode("AAAAAAAA")).thenReturn(true);
        when(links.existsByCode("BBBBBBBB")).thenReturn(false);

        Link link = service.create("https://example.com", null);

        assertEquals("BBBBBBBB", link.getCode());
    }

    @Test
    void retriesOnUniqueIndexViolation() {
        when(generator.generate()).thenReturn("AAAAAAAA", "BBBBBBBB");
        when(links.existsByCode(anyString())).thenReturn(false);
        when(links.saveAndFlush(any(Link.class)))
                .thenThrow(new DataIntegrityViolationException("dup"))
                .thenAnswer(i -> i.getArgument(0));

        assertEquals("BBBBBBBB", service.create("https://example.com", null).getCode());
    }

    @Test
    void rejectsWhenRetriesExhausted() {
        when(generator.generate()).thenReturn("AAAAAAAA");
        when(links.existsByCode(anyString())).thenReturn(true);

        assertThrows(CodeGenerationException.class, () -> service.create("https://example.com", null));
        verify(links, never()).saveAndFlush(any(Link.class));
    }

    @Test
    void rejectsExpiryAtCurrentInstant() {
        assertThrows(InvalidRequestException.class, () -> service.create("https://example.com", Instant.parse("2030-01-01T00:00:00Z")));
    }

    @Test
    void rejectsPastExpiry() {
        assertThrows(InvalidRequestException.class,
                () -> service.create("https://example.com", Instant.parse("2029-01-01T00:00:00Z")));
    }
}
