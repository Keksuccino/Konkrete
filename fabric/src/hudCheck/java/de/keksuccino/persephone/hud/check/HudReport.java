package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Shows what changed in the HUD of a new version of the game, for the Gradle task {@code hudReport}.<br>
 * It shows the same as the tests, but works before the mod compiles with the new version. That's why it must not use any class of the mod.
 */
public final class HudReport {

    private HudReport() {
    }

    /**
     * @param args The folder with the saved snapshots, and the file with the jars of NeoForge's patched game. The game of the fabric module has to be on the classpath.
     */
    public static void main(String[] args) throws IOException {
        Path saved = Path.of(args[0]);
        PartMapping parts = PartMapping.parse(Files.readString(saved.resolve("parts.txt")));
        print("MINECRAFT", saved.resolve("minecraft.txt"), parts, List.of(GameClasses.jarOf("net/minecraft/client/gui/Hud.class", "net/minecraft/client/gui/Gui.class")));
        print("NEOFORGE", saved.resolve("neoforge.txt"), parts, Files.readAllLines(Path.of(args[1])).stream().map(Path::of).toList());
    }

    private static void print(@NotNull String title, @NotNull Path file, @NotNull PartMapping parts, @NotNull List<Path> jars) throws IOException {
        HudSnapshot before = HudSnapshot.parse(Files.readString(file));
        HudSnapshot after = HudAnalyzer.analyze(new GameClasses(jars));
        HudSnapshotDiff changes = new HudSnapshotDiff(before, after);
        String text = HudMappingReport.describe(after, parts, changes) + SnapshotChangeReport.describe(changes.changes(), new HudCoverage(before, parts), new HudCoverage(after, parts));
        System.out.println("\n======== " + title + " ========\n" + (text.isEmpty() ? "\nNothing changed.\n" : text));
    }

}
