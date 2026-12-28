package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FallbackShaderSourceTest {

    private static final Identifier MOD_SHADER = Identifier.fromNamespaceAndPath("testmod", "core/shape");
    private static final Identifier MOD_INCLUDE = Identifier.fromNamespaceAndPath("testmod", "shape.glsl");
    private static final Identifier VANILLA_SHADER = Identifier.withDefaultNamespace("core/gui");
    private static final Identifier VANILLA_INCLUDE = Identifier.withDefaultNamespace("globals.glsl");

    private final RecordingSource vanilla = new RecordingSource();

    @Test
    void readsShadersOfModsFromTheResources() {
        FallbackShaderSource source = new FallbackShaderSource(this.vanilla, () -> resources(Map.of("testmod:shaders/core/shape.vsh", "vertex", "testmod:shaders/core/shape.fsh", "fragment")));
        assertEquals("vertex", source.getShader(MOD_SHADER, ShaderType.VERTEX));
        assertEquals("fragment", source.getShader(MOD_SHADER, ShaderType.FRAGMENT));
        assertEquals(List.of(), this.vanilla.requested);
    }

    @Test
    void leavesTheShadersOfMinecraftToVanilla() {
        FallbackShaderSource source = new FallbackShaderSource(this.vanilla, () -> fail("The resources of the client may not exist yet"));
        assertEquals("vanilla", source.getShader(VANILLA_SHADER, ShaderType.FRAGMENT));
        assertNull(source.getInclude(VANILLA_INCLUDE));
        assertEquals(List.of(VANILLA_SHADER, VANILLA_INCLUDE), this.vanilla.requested);
    }

    @Test
    void missingShadersAreNoProblem() {
        FallbackShaderSource source = new FallbackShaderSource(this.vanilla, () -> ResourceProvider.EMPTY);
        assertNull(source.getShader(MOD_SHADER, ShaderType.FRAGMENT));
        assertNull(source.getInclude(MOD_INCLUDE));
        assertEquals(List.of(), this.vanilla.requested);
    }

    @Test
    void includesStayTheSameUntilTheSourceGetsClosed() {
        FallbackShaderSource source = new FallbackShaderSource(this.vanilla, () -> resources(Map.of("testmod:shaders/include/shape.glsl", "float shape();")));
        ShaderSource.CachedIncludeSource include;
        try {
            include = source.getInclude(MOD_INCLUDE);
        } catch (UnsatisfiedLinkError error) {
            assumeTrue(false, "The native library of LWJGL isn't available");
            return;
        }
        assertNotNull(include);
        assertSame(include, source.getInclude(MOD_INCLUDE));
        source.close();
        assertTrue(this.vanilla.closed);
    }

    private static ResourceProvider resources(Map<String, String> files) {
        return location -> Optional.ofNullable(files.get(location.toString())).map(content -> new Resource(null, () -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))));
    }

    private static final class RecordingSource implements ShaderSource {

        private final List<Identifier> requested = new ArrayList<>();
        private boolean closed;

        @Override
        public String getShader(Identifier id, ShaderType type) {
            this.requested.add(id);
            return "vanilla";
        }

        @Override
        public CachedIncludeSource getInclude(Identifier id) {
            this.requested.add(id);
            return null;
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

}
