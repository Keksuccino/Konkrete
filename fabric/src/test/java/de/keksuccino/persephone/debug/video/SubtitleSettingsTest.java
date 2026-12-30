package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class SubtitleSettingsTest {

    @Test
    void theyStartWithTheDefaultsOfThePlayer() {
        assertEquals(SubtitleOptions.DEFAULT, new SubtitleSettings().toOptions());
    }

    @Test
    void theStyleOnlyAppliesToWebVttIfTheUserWantsIt() {
        SubtitleSettings settings = new SubtitleSettings();
        settings.size = 80.0F;
        settings.styleForWebVtt = true;
        SubtitleOptions options = settings.toOptions();
        assertEquals(80.0F, options.style().size());
        assertSame(options.style(), options.webVttStyle());
    }

}
