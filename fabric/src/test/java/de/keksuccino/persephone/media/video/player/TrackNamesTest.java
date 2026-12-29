package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackNamesTest {

    @Test
    void languagesAreInTheLanguageOfTheGameAndStartWithACapitalLetter() {
        assertEquals("Allemand", name("de", null, Locale.FRENCH));
        assertEquals(Locale.JAPANESE.getDisplayLanguage(Locale.GERMAN), name("ja", null, Locale.GERMAN));
        assertEquals(Locale.forLanguageTag("pt-BR").getDisplayName(Locale.ENGLISH), name("pt-BR", null, Locale.ENGLISH));
        // The codes of the game that no real language has
        assertTrue(name("de", null, Locale.forLanguageTag("lol-us")).length() > 1);
    }

    @Test
    void titlesAreMoreImportantThanFlags() {
        assertEquals("German - Extras", name("de", "Extras", Locale.ENGLISH, TrackFlag.FORCED));
        assertEquals("Extras", name(null, "Extras", Locale.ENGLISH, TrackFlag.FORCED));
        assertEquals("German - persephone.video_player.track.commentary", name("de", null, Locale.ENGLISH, TrackFlag.HEARING_IMPAIRED, TrackFlag.COMMENTARY, TrackFlag.DEFAULT));
        assertEquals("persephone.video_player.track.forced", name(null, null, Locale.ENGLISH, TrackFlag.FORCED));
        // These two don't help anybody to choose
        assertEquals("German", name("de", null, Locale.ENGLISH, TrackFlag.DEFAULT, TrackFlag.ORIGINAL));
    }

    @Test
    void tracksWithoutAnyInformationHaveANumber() {
        TranslatableContents contents = assertInstanceOf(TranslatableContents.class, TrackNames.get(track(null, null), Locale.ENGLISH).getContents());
        assertEquals("persephone.video_player.track", contents.getKey());
        assertArrayEquals(new Object[]{3L}, contents.getArgs());
    }

    private static String name(String language, String title, Locale locale, TrackFlag... flags) {
        return TrackNames.get(track(language, title, flags), locale).getString();
    }

    private static TrackInfo track(String language, String title, TrackFlag... flags) {
        return new TrackInfo(3L, TrackType.AUDIO, "Opus", language, title, Set.copyOf(List.of(flags)), null);
    }

}
