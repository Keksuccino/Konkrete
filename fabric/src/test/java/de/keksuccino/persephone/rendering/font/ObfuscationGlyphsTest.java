package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObfuscationGlyphsTest {

    @ParameterizedTest
    @CsvSource({
            "noto_sans/noto_sans.woff2, abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ÄßéПриветЖщΕλληνικά",
            "noto_sans/noto_sans_jp.woff2, 日本語の設定カタカナ",
            "noto_sans/noto_sans_kr.woff2, 한국어설정",
            "noto_sans/noto_sans_sc.woff2, 简体中文设置"
    })
    void everyCharacterGetsReplacedBySimilarOnes(String file, String text) {
        SmoothFont font = TestFonts.font(file);
        LoadedFace face = font.family().face(0);
        assertNotNull(face);
        for (int variant = 0; variant < FontVariant.COUNT; variant++) {
            ObfuscationGlyphs glyphs = face.obfuscationGlyphs(variant);
            for (int i = 0; i < text.length(); i++) {
                String character = text.substring(i, i + 1);
                float width = TestFonts.layout(font, character).width;
                Set<Integer> looks = new HashSet<>();
                for (int number = -100; number < 100; number++) {
                    ObfuscationGlyphs.Glyph glyph = glyphs.pick(-1, width, number);
                    looks.add(glyph.id());
                    assertEquals(width, glyph.width(), 0.16F, character);
                }
                assertTrue(looks.size() >= 4, character + " only has " + looks.size());
            }
        }
    }

    @Test
    void accentsWithoutWidthStay() {
        LoadedFace face = TestFonts.font(TestFonts.BASE).family().face(0);
        assertEquals(new ObfuscationGlyphs.Glyph(5, 0.0F), face.obfuscationGlyphs(0).pick(5, 0.0F, 1));
    }

}
