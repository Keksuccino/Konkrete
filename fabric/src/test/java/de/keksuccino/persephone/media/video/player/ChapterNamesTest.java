package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterType;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ChapterNamesTest {

    @Test
    void chaptersWithoutANameShowTheirNumber() {
        Chapter named = new Chapter(2, 0, 0L, 1L, ChapterType.CONTENT, List.of(new Chapter.Name("Ende", "de"), new Chapter.Name("End", "en")));
        assertEquals("Ende", ChapterNames.get(named, Locale.GERMANY).getString());
        assertEquals("End", ChapterNames.get(named, Locale.JAPAN).getString());
        TranslatableContents contents = (TranslatableContents) ChapterNames.get(new Chapter(3, 0, 1L, 2L, ChapterType.CONTENT, List.of()), Locale.GERMANY).getContents();
        assertArrayEquals(new Object[]{3}, contents.getArgs());
    }

}
