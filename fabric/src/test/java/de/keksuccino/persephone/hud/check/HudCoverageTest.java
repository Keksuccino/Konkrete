package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudCoverageTest {

    private static final HudSnapshot SNAPSHOT = HudSnapshot.parse("""
            entry Gui.extract(Graphics)

            method Gui.extract(Graphics)
                call Hud.extractOverlay textures/misc/snow.png
                call Hud.extractHotbar
                lambda LayerManager.add title
                    call Hud.extractTitle
                call MouseHandler.drawDebugMouseInfo

            method Hud.extractOverlay(Graphics, Identifier)
                draw blit <parameter>

            method Hud.extractHotbar(Graphics)
                draw blitSprite hud/hotbar
                call Hud.extractSlot

            method Hud.extractSlot(Graphics)
                draw item

            method Hud.extractTitle(Graphics)
                draw text

            method MouseHandler.drawDebugMouseInfo(Graphics)
                draw text
            """);
    private static final PartMapping.Rule OVERLAY = rule("Hud.extractOverlay", "overlay");
    private static final PartMapping.Rule HOTBAR = rule("Hud.extractHotbar", "hotbar");
    private static final PartMapping.Rule TITLE = rule("Hud.extractTitle", "title");

    @NotNull
    private static PartMapping.Rule rule(@NotNull String method, @NotNull String... parts) {
        return new PartMapping.Rule("", method, List.of(parts));
    }

    @NotNull
    private static HudCoverage cover(@NotNull PartMapping.Rule... rules) {
        return new HudCoverage(SNAPSHOT, new PartMapping(List.of(rules)));
    }

    @Test
    void completeMappingHasNoProblems() {
        HudCoverage coverage = cover(OVERLAY, HOTBAR, TITLE);
        assertEquals(List.of(), coverage.uncovered());
        assertEquals(Map.of(), coverage.brokenRules());
        assertEquals(Set.of("hotbar"), coverage.partsOf("Hud.extractSlot"));
    }

    @Test
    void drawingOutsideOfEveryPartGetsFoundWithItsWay() {
        HudCoverage coverage = cover(OVERLAY, HOTBAR);
        assertEquals(1, coverage.uncovered().size());
        assertEquals(List.of("Gui.extract(Graphics)", "Hud.extractTitle(Graphics)"), coverage.uncovered().getFirst().path());
    }

    @Test
    void ruleWithoutCodeIsBroken() {
        PartMapping.Rule gone = rule("Hud.extractGone", "gone");
        assertEquals(Set.of(gone), cover(OVERLAY, HOTBAR, TITLE, gone).brokenRules().keySet());
    }

    @Test
    void reportKnowsTheNewPlaceOfAPart() {
        HudSnapshot moved = HudSnapshot.parse(SNAPSHOT.toText().replace("Hud.extractHotbar", "HotbarOverlay.extract"));
        String report = HudMappingReport.describe(moved, new PartMapping(List.of(OVERLAY, HOTBAR, TITLE)), new HudSnapshotDiff(SNAPSHOT, moved));
        assertTrue(report.contains("hotbar: ") && report.contains("HotbarOverlay.extract"), report);
        assertFalse(report.contains("extractSlot"), report);
    }

    @Test
    void methodsWithMoreThanOnePartNeedADecision() {
        assertFalse(cover(rule("Hud.extractHotbar", "hotbar", "hotbar/offhand")).isInsideParts("Hud.extractHotbar"));
        assertTrue(cover(HOTBAR).isInsideParts("Hud.extractHotbar"));
        assertFalse(cover(HOTBAR).isInsideParts("Gui.extract"));
    }

}
