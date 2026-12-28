package de.keksuccino.persephone.rendering.icon;

import de.keksuccino.persephone.rendering.font.FontFile;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.io.BufferedReader;
import java.io.StringReader;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IconFontTest {

    private static final FontFile FILE = FontFile.of(Identifier.fromNamespaceAndPath("persephone", "font/test.ttf"));

    @Test
    void readsCodepointFiles() {
        String file = """
                # Icons
                home e88a
                10k\tE951   # with a number

                broken
                too many parts
                wrong xyz
                outside 110000
                """;
        assertEquals(Map.of("home", 0xE88A, "10k", 0xE951), IconFont.parseCodepoints(new BufferedReader(new StringReader(file))));
    }

    @Test
    void findsIconsByName() {
        IconFont font = IconFont.builder(FILE).names(Map.of("home", 0xE88A)).build();
        Icon save = font.register("save", 0xE161);
        assertSame(save, font.get("save"));
        assertEquals(0xE88A, font.get("home").getCodepoint());
        assertNull(font.get("missing"));
        assertEquals(2, font.getIcons().size());
        assertSame(MaterialIcons.HOME, MaterialIcons.get("home"));
    }

    @Test
    void iconsNeedAStyleToWorkInText() {
        assertThrows(IllegalStateException.class, () -> IconFont.builder(FILE).build().register("home", 0xE88A).toComponent());
    }

}
