package de.keksuccino.persephone.media.subtitle.vtt.file;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings.Alignment;
import de.keksuccino.persephone.media.subtitle.vtt.file.CueSettings.WritingDirection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CueSettingsTest {

    private static CueSettings parse(String text) {
        return CueSettings.parse(text, List.of());
    }

    @Test
    void readsLines() {
        assertTrue(Double.isNaN(parse("").line()));
        assertEquals(5.0, parse("line:5").line());
        assertTrue(parse("line:-3").snapsToLines());
        assertEquals(-3.0, parse("line:-3").line());
        assertEquals(12.5, parse("line:12.5%").line());
        assertFalse(parse("line:12.5%").snapsToLines());
        assertEquals(Alignment.CENTER, parse("line:10%,center").lineAlign());
        assertEquals(Alignment.END, parse("line:1,end").lineAlign());
    }

    @Test
    void readsPositionsAndSizes() {
        CueSettings settings = parse(" \tposition:20%,line-left\tsize:33.3%  align:right vertical:lr");
        assertEquals(new CueSettings(WritingDirection.VERTICAL_GROWING_RIGHT, true, Double.NaN, Alignment.START, 20.0, Alignment.LEFT, 33.3, Alignment.RIGHT, null), settings);
        assertEquals(WritingDirection.VERTICAL_GROWING_LEFT, parse("vertical:rl").direction());
        assertEquals(Alignment.RIGHT, parse("position:0%,line-right").positionAlign());
        // The last one wins
        assertEquals(30.0, parse("size:20% size:30%").size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"line:", "line:x", "line:101%", "line:-1%", "line:5,middle", "line:--5", "line:5-", "line:%", "position:20", "position:101%", "position:20%,left", "position:20%,start", "size:50", "size:-5%", "size:1.2.3%", "align:middle", "align:LEFT", "vertical:tb", "region:x", "Line:5", "line=5", ":5", "foo:bar", "-->"})
    void leavesOutWrongSettings(String text) {
        assertEquals(CueSettings.DEFAULT, parse(text));
        assertEquals(Alignment.START, parse(text + " align:start").align());
    }

    @Test
    void findsAutomaticPositions() {
        assertEquals(50.0, CueSettings.DEFAULT.getComputedPosition());
        assertEquals(Alignment.CENTER, CueSettings.DEFAULT.getComputedPositionAlign(false));
        assertEquals(0.0, parse("align:left").getComputedPosition());
        assertEquals(100.0, parse("align:right").getComputedPosition());
        assertEquals(50.0, parse("align:start").getComputedPosition());
        assertEquals(Alignment.LEFT, parse("align:start").getComputedPositionAlign(false));
        assertEquals(Alignment.RIGHT, parse("align:start").getComputedPositionAlign(true));
        assertEquals(Alignment.LEFT, parse("align:end").getComputedPositionAlign(true));
        assertEquals(Alignment.CENTER, parse("align:left position:10%,center").getComputedPositionAlign(false));
    }

}
