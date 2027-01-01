package de.keksuccino.persephone.hud.file;

import de.keksuccino.persephone.hud.weave.ModSources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * A mod with a HUD, for the tests of the HUD files.
 */
public final class SampleHud {

    private SampleHud() {
    }

    static void drawAll(Object graphics) {
    }

    static void onChange(String part, Map<String, Object> state) {
    }

    interface Module {

        void draw(Object graphics);

        default String getId() {
            return "module";
        }

    }

    static class Clock implements Module {

        private final String name = "The Clock";

        @Override
        public void draw(Object graphics) {
        }

        @Override
        public String getId() {
            return "My Clock!";
        }

    }

    static final class BigClock extends Clock {
    }

    static final class Radar implements Module {

        @Override
        public void draw(Object graphics) {
        }

    }

    public record Mods(@NotNull Path configDirectory) implements ModSources {

        @Override
        @NotNull
        public String getModOfClass(@NotNull String internalName) {
            return "sample";
        }

        /** Like in the game, classes of Java are not readable. */
        @Override
        @Nullable
        public InputStream openClass(@NotNull String internalName) {
            return internalName.startsWith("java/") ? null : SampleHud.class.getClassLoader().getResourceAsStream(internalName + ".class");
        }

        @Override
        @NotNull
        public Collection<String> getModIds() {
            return List.of("sample");
        }

        @Override
        public boolean needs(@NotNull String modId, @NotNull String otherModId) {
            return false;
        }

        @Override
        @NotNull
        public Collection<Path> getClassRoots() {
            return List.of();
        }

        @Override
        @Nullable
        public InputStream openFile(@NotNull String modId, @NotNull String path) {
            return null;
        }

        @Override
        @NotNull
        public Path getConfigDirectory() {
            return this.configDirectory;
        }

        @Override
        @NotNull
        public Path getGameDirectory() {
            return this.configDirectory;
        }

        @Override
        public void startTransforming() {
        }

    }

}
