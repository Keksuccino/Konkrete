package de.keksuccino.persephone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentHeadersTest {

    @Test
    void parsesContentTypes() {
        ContentType type = ContentType.parse("Text/HTML ; Charset=\"iso-8859-1\"");
        assertEquals(new ContentType("text/html", StandardCharsets.ISO_8859_1), type);
        assertTrue(type.is("text/html"));
        assertTrue(type.is("TEXT/*"));
        assertFalse(type.is("image/*"));
        assertNull(ContentType.parse("text/plain; charset=nonsense").charset());
        assertEquals(ContentType.UNKNOWN, ContentType.parse(null));
        assertEquals(ContentType.UNKNOWN, ContentType.parse("nonsense"));
    }

    @Test
    void knowsCommonExtensions() {
        assertEquals("image/jpeg", ContentType.ofExtension("JPEG").mimeType());
        assertEquals("jpg", ContentType.parse("image/jpeg").getExtension());
        assertEquals(ContentType.UNKNOWN, ContentType.ofExtension("nonsense"));
        assertNull(ContentType.UNKNOWN.getExtension());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '>', quoteCharacter = '`', value = {
            "attachment; filename=file.zip > file.zip",
            "attachment; filename=\"a; b \\\"c\\\".zip\"; size=1 > a; b \"c\".zip",
            "attachment; FileName = \"file.zip\" > file.zip",
            "attachment; filename=\"old.zip\"; filename*=UTF-8''na%C3%AFve%20+1.zip > naïve +1.zip",
            "attachment; filename*=iso-8859-1'en'%FCber.zip > über.zip",
            "attachment; filename=\"c++.zip\" > c++.zip",
            "attachment; filename=\"my%20file.zip\" > my file.zip"
    })
    void findsFileNames(String header, String expected) {
        assertEquals(expected, ContentDisposition.parseFileName(header));
    }

    @Test
    void readsUtf8FileNamesThatJavaDecodedWrong() {
        String rawHeader = new String("attachment; filename=\"über.zip\"".getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        assertEquals("über.zip", ContentDisposition.parseFileName(rawHeader));
        assertEquals("über.zip", ContentDisposition.parseFileName("attachment; filename=\"über.zip\""));
        assertNull(ContentDisposition.parseFileName("inline"));
        assertNull(ContentDisposition.parseFileName(null));
    }

    @Test
    void readsRetryDelays() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        assertEquals(Duration.ofSeconds(5L), HeaderText.parseRetryDelay("5", now));
        assertEquals(Duration.ofSeconds(10L), HeaderText.parseRetryDelay("Thu, 01 Jan 2026 00:00:10 GMT", now));
        assertEquals(Duration.ZERO, HeaderText.parseRetryDelay("Wed, 31 Dec 2025 00:00:00 GMT", now));
        assertNull(HeaderText.parseRetryDelay("nonsense", now));
        assertNull(HeaderText.parseRetryDelay(null, now));
    }

    @Test
    void retriesGetSlowerAndEnd() {
        WebRetry retry = new WebRetry(3, Duration.ofMillis(100L), Duration.ofMillis(300L));
        for (int i = 0; i < 20; i++) {
            assertTrue(retry.getDelay(0, null).toMillis() >= 75L);
            assertTrue(retry.getDelay(0, null).toMillis() <= 100L);
            assertTrue(retry.getDelay(2, null).toMillis() >= 225L);
            assertTrue(retry.getDelay(2, null).toMillis() <= 300L);
        }
        assertNull(retry.getDelay(3, null));
        assertEquals(Duration.ofMillis(300L), retry.getDelay(0, Duration.ofMillis(300L)));
        assertNull(retry.getDelay(0, Duration.ofSeconds(1L)));
        assertTrue(new WebRetry(Integer.MAX_VALUE, Duration.ofSeconds(1L), Duration.ofMinutes(1L)).getDelay(1_000_000, null).toMillis() <= 60_000L);
    }

    @Test
    void survivesHugeFileNames() {
        String name = "a".repeat(100_000);
        assertEquals(name, ContentDisposition.parseFileName("attachment; filename=\"" + name + "\""));
        assertNotNull(ContentDisposition.parseFileName("attachment; filename=\"" + "\\".repeat(100_001)));
    }

}
