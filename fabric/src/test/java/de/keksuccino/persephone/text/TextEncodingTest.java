package de.keksuccino.persephone.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEncodingTest {

    @Test
    void convertsBase64() {
        assertEquals("R3LDvMOfZSDwn5iA", TextEncoding.encodeBase64("Grüße 😀"));
        assertEquals("Grüße 😀", TextEncoding.decodeBase64Text("R3LDvMOfZSDwn5iA"));
        assertEquals("ab", TextEncoding.decodeBase64Text(" YW\nI "));
        assertArrayEquals(new byte[]{-5, -1}, TextEncoding.decodeBase64("-_8"));
        assertArrayEquals(new byte[]{-5, -1}, TextEncoding.decodeBase64("+/8="));
        assertEquals("", TextEncoding.decodeBase64Text(""));
        assertNull(TextEncoding.decodeBase64Text("not base64!"));
        assertNull(TextEncoding.decodeBase64("A"));
    }

    @Test
    void convertsHex() {
        assertEquals("00ff1a", TextEncoding.encodeHex(new byte[]{0, -1, 26}));
        assertArrayEquals(new byte[]{0, -1, 26}, TextEncoding.decodeHex("00FF1a"));
        assertNull(TextEncoding.decodeHex("0"));
        assertNull(TextEncoding.decodeHex("zz"));
    }

}
