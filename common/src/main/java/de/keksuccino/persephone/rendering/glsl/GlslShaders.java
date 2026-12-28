package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.jetbrains.annotations.NotNull;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * All shaders that own something on the GPU. Frees the ones that nobody renders anymore, and all of them when the game closes.
 */
final class GlslShaders {

    private static final long CHECK_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2L);
    /** About 10 seconds. Counting the checks instead of the time makes sure that shaders don't get closed because the game froze. */
    private static final int MAX_UNUSED_CHECKS = 5;
    private static final Set<GlslShader> SHADERS = Collections.newSetFromMap(new IdentityHashMap<>());

    private static long lastCheckNanos = System.nanoTime();

    static {
        ClientHooks.TICK_END.register(GlslShaders::check);
        ClientHooks.onShutdown(() -> List.copyOf(SHADERS).forEach(GlslShader::free));
    }

    private GlslShaders() {
    }

    static void add(@NotNull GlslShader shader) {
        SHADERS.add(shader);
    }

    static void remove(@NotNull GlslShader shader) {
        SHADERS.remove(shader);
    }

    private static void check() {
        long nanos = System.nanoTime();
        if ((nanos - lastCheckNanos) < CHECK_INTERVAL_NANOS) return;
        lastCheckNanos = nanos;
        for (GlslShader shader : List.copyOf(SHADERS)) {
            if (shader.isUnusedSince(MAX_UNUSED_CHECKS)) shader.free();
        }
        GlslPrograms.closeUnused();
    }

}
