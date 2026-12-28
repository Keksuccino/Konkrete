package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.jetbrains.annotations.NotNull;
import java.util.HashMap;
import java.util.Map;

/**
 * Compiles every shader only once, also if multiple shaders use the same code or if a screen gets closed and opened again. This includes code with errors, which would otherwise fill the log.
 */
final class GlslPrograms {

    /** About 5 minutes, so opening the same screen again is still fast. */
    private static final int MAX_UNUSED_CHECKS = 150;
    private static final Map<GlslProgram.Key, GlslProgram> PROGRAMS = new HashMap<>();

    static {
        // The programs don't depend on resources, but users expect that everything gets loaded again
        ClientHooks.RELOAD_START.register(GlslPrograms::closeAll);
        ClientHooks.onShutdown(GlslPrograms::closeAll);
    }

    private GlslPrograms() {
    }

    /**
     * Programs can get closed at any time between two frames, so check {@link GlslProgram#isClosed()} before using one again.
     */
    @NotNull
    static GlslProgram get(@NotNull GlslProgram.Key key) {
        return PROGRAMS.computeIfAbsent(key, GlslProgram::compile);
    }

    /**
     * Gets called every few seconds. Users can change the code of a shader again and again, and every version creates a new program.
     */
    static void closeUnused() {
        PROGRAMS.values().removeIf(program -> {
            if (!program.isUnusedSince(MAX_UNUSED_CHECKS)) return false;
            program.close();
            return true;
        });
    }

    private static void closeAll() {
        PROGRAMS.values().forEach(GlslProgram::close);
        PROGRAMS.clear();
    }

}
