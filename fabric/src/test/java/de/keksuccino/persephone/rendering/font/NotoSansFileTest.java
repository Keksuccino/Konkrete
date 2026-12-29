package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotoSansFileTest {

    private static LoadedFace load(NotoSansFile file) throws IOException {
        try (InputStream in = NotoSansFileTest.class.getResourceAsStream("/assets/persephone/" + file.path())) {
            return LoadedFace.read(in);
        }
    }

    /**
     * Nobody asks a file for other characters, so the list has to have all letters of its script.
     */
    @ParameterizedTest
    @EnumSource(value = NotoSansFile.class, mode = EnumSource.Mode.MATCH_ALL, names = "(?!MAIN|JAPANESE|KOREAN|.*CHINESE|.*EMOJI).*")
    void everyLetterCanGetFound(NotoSansFile file) throws IOException {
        LoadedFace face = load(file);
        Character.UnicodeScript script = Character.UnicodeScript.forName(file.name());
        int[] letters = IntStream.rangeClosed(0, Character.MAX_CODE_POINT).filter(codepoint -> (Character.UnicodeScript.of(codepoint) == script) && face.canDisplay(codepoint)).toArray();
        assertTrue(letters.length > 25);
        for (int letter : letters) assertEquals(file, NotoSansFile.findByScript(letter), () -> Integer.toHexString(letter));
    }

    @Test
    void commonCharactersBelongToNoScript() {
        for (int codepoint : new int[]{'A', '1', 0x4E00, 0xAC00, 0x1F600, 0x2764, -1, Character.MAX_CODE_POINT}) assertNull(NotoSansFile.findByScript(codepoint));
        for (NotoSansFile file : List.of(NotoSansFile.MAIN, NotoSansFile.JAPANESE, NotoSansFile.EMOJI)) assertFalse(file.hasOwnScript());
    }

}
