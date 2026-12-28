package de.keksuccino.persephone.rendering.shape;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.device.DeviceFeatures;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.HintsAndWorkarounds;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compiles the shaders the way Minecraft does it, which is the same for OpenGL and Vulkan.
 */
class ShapeShaderTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shadersCompileAndMatchThePipeline(boolean textured) throws Exception {
        GuiPipeline guiPipeline = textured ? ShapePipelines.TEXTURED : ShapePipelines.PLAIN;
        RenderPipeline pipeline = guiPipeline.pipeline();
        try (GlslCompiler compiler = new GlslCompiler(); ClasspathShaderSource source = new ClasspathShaderSource(); SpvModule vertexShader = compile(compiler, source, pipeline, ShaderType.VERTEX); SpvModule fragmentShader = compile(compiler, source, pipeline, ShaderType.FRAGMENT)) {
            // Minecraft silently ignores attributes the shader doesn't know
            Set<String> attributes = pipeline.getVertexFormatBinding(0).getElements().stream().map(VertexFormatElement::name).collect(Collectors.toSet());
            assertEquals(attributes, vertexShader.reflect().inputs().stream().map(SpvModule.Reflection.InterfaceVariable::name).collect(Collectors.toSet()));

            Map<Integer, String> outputs = byLocation(vertexShader.reflect().outputs());
            assertEquals(outputs, byLocation(fragmentShader.reflect().inputs()));

            Set<String> uniforms = BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts()).stream().map(BindGroupLayout.UniformDescription::name).collect(Collectors.toSet());
            Set<String> usedUniforms = new HashSet<>();
            for (SpvModule shader : List.of(vertexShader, fragmentShader)) shader.reflect().descriptors().forEach(descriptor -> usedUniforms.add(descriptor.name()));
            assertTrue(uniforms.containsAll(usedUniforms), () -> usedUniforms + " are not all in " + uniforms);
            assertEquals(textured, usedUniforms.contains("Sampler0"));
        }
    }

    private static Map<Integer, String> byLocation(List<SpvModule.Reflection.InterfaceVariable> variables) {
        // Built-in variables like gl_Position have no location
        return variables.stream().filter(variable -> !variable.name().startsWith("gl_") && !variable.name().isEmpty()).collect(Collectors.toMap(SpvModule.Reflection.InterfaceVariable::location, SpvModule.Reflection.InterfaceVariable::name));
    }

    private static SpvModule compile(GlslCompiler compiler, ShaderSource source, RenderPipeline pipeline, ShaderType type) throws Exception {
        DeviceFeatures features = new DeviceFeatures(false, false, false, false, false, false, false, false, false);
        DeviceInfo device = new DeviceInfo("", "", "", true, "", 1.0F, null, features, Set.of(), new HintsAndWorkarounds(false, false, false, false), null);
        Identifier shader = pipeline.getShaders().get(type);
        return new SPIRVModule(shader.toString(), compiler.compileToSpv(shader.toString(), source.getShader(shader, type), type, pipeline.getShaderDefines(), source, device), type, "main");
    }

    private static final class ClasspathShaderSource implements ShaderSource {

        private final Map<Identifier, CachedIncludeSource> includes = new HashMap<>();

        @Override
        public @NotNull String getShader(@NotNull Identifier id, @NotNull ShaderType type) {
            return read(id, type.getExtension());
        }

        @Override
        public @Nullable CachedIncludeSource getInclude(@NotNull Identifier id) {
            return this.includes.computeIfAbsent(id, include -> CachedIncludeSource.create(include, read(include.withPrefix("include/"), "")));
        }

        private static String read(Identifier id, String extension) {
            String path = "assets/" + id.getNamespace() + "/shaders/" + id.getPath() + extension;
            try (InputStream stream = ShapeShaderTest.class.getClassLoader().getResourceAsStream(path)) {
                if (stream == null) throw new IllegalArgumentException("Missing shader: " + path);
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

        @Override
        public void close() {
            this.includes.values().forEach(CachedIncludeSource::close);
        }

    }

}
