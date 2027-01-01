package de.keksuccino.persephone.hud.check;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudSnapshotDiffTest {

    private static final String BEFORE = """
            entry Gui.extract(Graphics)

            method Gui.extract(Graphics)
                call Hud.extractFood
                call Hud.extractHotbar

            method Hud.extractFood(Graphics, int)
                draw blitSprite Pipeline.TEXTURED {hud/food_empty|hud/food_empty_hunger} | $int1, h-39, 9, 9
                draw blitSprite Pipeline.TEXTURED {hud/food_full|hud/food_full_hunger} | $int1, h-39, 9, 9

            method Hud.extractHotbar(Graphics)
                layer nextStratum
                draw blitSprite Pipeline.TEXTURED hud/hotbar | w/2-91, h-22, 182, 22
                draw blitSprite Pipeline.TEXTURED hud/hotbar_attack_indicator | w/2+97, h-20, 18, 18
                draw text | getName(), w/2, h-59, -1

            textures Hud.HeartType.getSprite()
                hud/heart/full
                hud/heart/half

            everything gets collected by
                GuiRenderState.addText(GuiTextRenderState)

            sprites without code
                hud/locator_bar_dot/bowtie
            """;

    private static List<SnapshotChange> changesAfter(String... replacements) {
        String after = BEFORE;
        for (int i = 0; i < replacements.length; i += 2) {
            assertTrue(after.contains(replacements[i]), replacements[i]);
            after = after.replace(replacements[i], replacements[i + 1]);
        }
        return new HudSnapshotDiff(HudSnapshot.parse(BEFORE), HudSnapshot.parse(after)).changes();
    }

    private static List<SnapshotChange.Kind> kindsAfter(String... replacements) {
        return changesAfter(replacements).stream().map(SnapshotChange::kind).toList();
    }

    @Test
    void textFormatSurvivesSavingAndLoading() {
        HudSnapshot snapshot = HudSnapshot.parse(BEFORE);
        assertEquals(snapshot, HudSnapshot.parse(snapshot.toText()));
        assertEquals(BEFORE, snapshot.toText());
    }

    @Test
    void sameHudHasNoChanges() {
        assertEquals(List.of(), changesAfter());
    }

    @Test
    void renamedMethodIsASingleChange() {
        List<SnapshotChange> changes = changesAfter("extractFood", "extractHunger");
        assertEquals(List.of(SnapshotChange.Kind.MOVED), changes.stream().map(SnapshotChange::kind).toList());
        assertEquals(List.of("Hud.extractFood"), changes.getFirst().before());
        assertEquals(List.of("Hud.extractHunger"), changes.getFirst().after());
    }

    @Test
    void methodThatMovedToAnotherClassGetsFollowed() {
        HudSnapshotDiff diff = new HudSnapshotDiff(HudSnapshot.parse(BEFORE), HudSnapshot.parse(BEFORE.replace("Hud.extractFood", "FoodOverlay.extract")));
        assertEquals("FoodOverlay.extract", diff.newName("Hud.extractFood"));
        assertEquals("Hud.extractHotbar", diff.newName("Hud.extractHotbar"));
        assertEquals(1, diff.changes().size());
    }

    @Test
    void renamedPipelineDoesNotHideOtherChanges() {
        assertEquals(List.of(SnapshotChange.Kind.ADDED, SnapshotChange.Kind.DETAILS), kindsAfter("Pipeline.TEXTURED", "GuiPipeline.TEXTURED", "    layer nextStratum\n", "    layer nextStratum\n    draw blitSprite GuiPipeline.TEXTURED hud/new | 0, 0, 9, 9\n"));
    }

    @Test
    void splitMethodShowsWhatMoved() {
        List<SnapshotChange> changes = changesAfter("    draw blitSprite Pipeline.TEXTURED hud/hotbar_attack_indicator | w/2+97, h-20, 18, 18\n", "", "    call Hud.extractHotbar\n", "    call Hud.extractHotbar\n    call Hud.extractAttackIndicator\n",
                "textures Hud", "method Hud.extractAttackIndicator(Graphics)\n    draw blitSprite Pipeline.TEXTURED hud/hotbar_attack_indicator | w/2+97, h-20, 18, 18\n\ntextures Hud");
        SnapshotChange moved = changes.stream().filter(change -> change.kind() == SnapshotChange.Kind.MOVED).findFirst().orElseThrow();
        assertEquals(List.of("Hud.extractHotbar"), moved.before());
        assertEquals(List.of("Hud.extractAttackIndicator"), moved.after());
        assertTrue(changes.stream().noneMatch(change -> change.kind() == SnapshotChange.Kind.ADDED || change.kind() == SnapshotChange.Kind.REMOVED));
    }

    @Test
    void otherPositionsAreOnlyDetails() {
        assertEquals(List.of(SnapshotChange.Kind.DETAILS), kindsAfter("h-22, 182, 22", "h-23, 182, 22"));
    }

    @Test
    void otherParametersGetReported() {
        assertEquals(List.of(SnapshotChange.Kind.PARAMETERS), kindsAfter("extractFood(Graphics, int)", "extractFood(Graphics, int, Player)"));
    }

    @Test
    void newWaysToDrawGetReported() {
        assertEquals(List.of(SnapshotChange.Kind.ADDED), kindsAfter("    GuiRenderState.addText(GuiTextRenderState)\n", "    GuiRenderState.addText(GuiTextRenderState)\n    GuiRenderState.addVideo(Video)\n"));
    }

    @Test
    void newTexturesAndSpritesGetReported() {
        assertEquals(List.of(SnapshotChange.Kind.ADDED), kindsAfter("    hud/heart/half\n", "    hud/heart/half\n    hud/heart/quarter\n"));
        assertEquals(List.of(SnapshotChange.Kind.REMOVED), kindsAfter("    hud/locator_bar_dot/bowtie\n", ""));
    }

}
