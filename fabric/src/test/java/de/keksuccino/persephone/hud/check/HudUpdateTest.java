package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Warns about changes of the HUD in a new version of Minecraft or NeoForge. These tests only read the code of the game, so they can only fail after an update of the game, or after somebody changed
 * {@link de.keksuccino.persephone.hud.weave.VanillaHudMap}.
 */
class HudUpdateTest {

    /**
     * Only saves the mapping for the Gradle task {@code hudReport}. It's no state of the game, so there is nothing to compare.
     */
    @Test
    void mappingGetsSavedForTheReport() {
        PartMapping mapping = MappedHud.readMapping();
        new SnapshotFile("parts.txt", TestGame.MINECRAFT.version(), mapping.toText());
        assertEquals(mapping, PartMapping.parse(mapping.toText()));
    }

    /**
     * Everything that gets drawn belongs to a part, and every part still gets drawn.
     */
    @ParameterizedTest
    @EnumSource
    void mappingFitsToTheGame(@NotNull TestGame game) {
        HudSnapshotDiff changes = new HudSnapshotDiff(HudSnapshot.parse(game.snapshotFile().load()), game.current());
        String problems = HudMappingReport.describe(game.current(), MappedHud.readMapping(), changes);
        if (problems.isEmpty()) return;
        fail("The HUD parts of Persephone don't fit to " + game.version() + " anymore.\n" + problems + """

                WHAT TO DO
                  Broken parts: change their method in VanillaHudMap.
                  Not mapped: add the method to VanillaHudMap, either for an existing part or for a new one. A new part also needs a constant in VanillaHudParts and a name in all language files.
                  If the class is new: add it to HUD_CLASSES in HudWeaver and to MixinHudClasses too.
                  Not a part at all: add the method to PartMapping.IGNORED.
                """);
    }

    /**
     * The HUD is still the same as in the last version that somebody looked at.
     */
    @ParameterizedTest
    @EnumSource
    void hudIsStillTheSame(@NotNull TestGame game) {
        SnapshotFile file = game.snapshotFile();
        HudSnapshot saved = HudSnapshot.parse(file.load());
        HudSnapshotDiff changes = new HudSnapshotDiff(saved, game.current());
        if (changes.changes().isEmpty()) return;
        PartMapping mapping = MappedHud.readMapping();
        fail("The HUD changed " + file.versions() + ".\n" + SnapshotChangeReport.describe(changes.changes(), new HudCoverage(saved, mapping), new HudCoverage(game.current(), mapping)) + file.nextSteps());
    }

}
