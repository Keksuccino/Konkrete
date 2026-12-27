package de.keksuccino.persephone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LinkOpenerTest {

    @Test
    void acceptsWebLinksAndSimpleMailLinks() {
        assertEquals(URI.create("https://example.com/a%20b"), LinkOpener.parse(" https://example.com/a b "));
        assertEquals(URI.create("mailto:someone@example.com"), LinkOpener.parse("mailto:someone@example.com"));
        assertEquals(URI.create("mailto:a@example.com?Subject=Pack%20feedback&body=Hello!&cc=b@example.com"), LinkOpener.parse("MAILTO:a@example.com?Subject=Pack feedback&body=Hello!&cc=b@example.com"));
        assertEquals(URI.create("mailto:?to=a@example.com"), LinkOpener.parse("mailto:?to=a@example.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "example.com", "file:///etc/passwd", "steam://run/1", "C:\\Windows\\calc.exe", "javascript:alert(1)", "mailto:a@example.com?attach=/etc/passwd", "mailto:a@example.com?%61ttach=/etc/passwd", "mailto:a@example.com?subject=x;attach=/etc/passwd", "mailto:a@example.com&attach=/etc/passwd", "mailto:a@example.com%3Fattach=/etc/passwd", "mailto:a@example.com;attach=/etc/passwd"})
    void rejectsEverythingThatCouldRunCode(String link) {
        assertNull(LinkOpener.parse(link));
        assertThrows(UnsafeUrlException.class, () -> LinkOpener.open(link));
        assertFalse(LinkOpener.openQuietly(link));
    }

}
