package de.keksuccino.persephone.rendering.blur;

import com.mojang.blaze3d.pipeline.PipelineBuilder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.device.DeviceFeatures;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceLimits;
import com.mojang.renderpearl.api.device.DeviceType;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.HintsAndWorkarounds;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Compiles the shaders the same way as the game, up to the point where the driver would take over. This also finds uniforms that the pipelines and the shaders name differently.
 */
class BlurPipelinesTest {

    private static final DeviceInfo DEVICE = new DeviceInfo("Test", "Test", "Test", true, "Test", 1.0F, new DeviceLimits(1, 256, 16384, Integer.MAX_VALUE, 1, 1, 65536), new DeviceFeatures(false, false, false, false, false, false, false, false, false), Set.of(), new HintsAndWorkarounds(false, false, false, false), DeviceType.OTHER);

    @Test
    void pipelinesCompile() {
        FrontendGpuDevice device = new FrontendGpuDevice(createBackend(), new GpuDebugOptions(0, false, false, false, false, true));
        try (PipelineBuilder builder = new PipelineBuilder(device); ShaderSource shaders = new ResourceShaders()) {
            assertCompiles(builder, shaders, BlurPasses.DOWNSAMPLE_PIPELINE, BlurPasses.LEVEL_LAYOUT);
            assertCompiles(builder, shaders, BlurPasses.GAUSSIAN_PIPELINE, BlurPasses.LEVEL_LAYOUT);
            assertCompiles(builder, shaders, BlurPasses.COMPOSITE_PIPELINE, RenderPassLayouts.COLOR_ONLY);
        }
    }

    private static void assertCompiles(PipelineBuilder builder, ShaderSource shaders, RenderPipeline pipeline, RenderPassLayout layout) {
        assertNotNull(builder.compilePipeline(pipeline, layout.subpass(0), shaders).finishCompile(), () -> pipeline.getLocation() + " doesn't compile, the reason is in the log");
    }

    private static GpuDeviceBackend createBackend() {
        BackendRenderPipeline pipeline = fake(BackendRenderPipeline.class, null);
        return fake(GpuDeviceBackend.class, (BackendRenderPipeline.Pending)() -> pipeline);
    }

    private static <T> T fake(Class<T> type, Object pendingPipeline) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
            case "getDeviceInfo" -> DEVICE;
            case "compilePipeline" -> pendingPipeline;
            default -> null;
        }));
    }

    private static final class ResourceShaders implements ShaderSource {

        @Override
        public String getShader(Identifier id, ShaderType type) {
            return read(id.getNamespace(), id.getPath() + type.getExtension());
        }

        @Override
        public CachedIncludeSource getInclude(Identifier id) {
            return CachedIncludeSource.create(id, read(id.getNamespace(), "include/" + id.getPath()));
        }

        @Override
        public void close() {
        }

        private static String read(String namespace, String path) {
            try (InputStream stream = BlurPipelinesTest.class.getResourceAsStream("/assets/" + namespace + "/shaders/" + path)) {
                assertNotNull(stream, path);
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

    }

}
