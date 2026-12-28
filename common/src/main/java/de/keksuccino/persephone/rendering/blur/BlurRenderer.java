package de.keksuccino.persephone.rendering.blur;

import com.mojang.blaze3d.pipeline.RenderTarget;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.TimeUnit;

/**
 * Renders the blurred areas when the GUI renderer reaches them. Only keeps textures and buffers on the GPU while something gets blurred. Only use this in the render thread.
 */
final class BlurRenderer {

    private static final long MAX_IDLE_NANOS = TimeUnit.SECONDS.toNanos(10L);
    private static final BlurPlan PLAN = new BlurPlan();

    static {
        ClientHooks.FRAME_START.register(BlurRenderer::onFrameStart);
        ClientHooks.onShutdown(BlurRenderer::close);
    }

    @Nullable
    private static BlurPasses passes;
    private static boolean usedSinceFrameStart;
    private static long lastUseNanos;

    private BlurRenderer() {
    }

    static void render(@NotNull BlurArea area) {
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        double guiScale = GuiScale.get();
        BlurStyle style = area.style();
        BlurKernel kernel = style.showsBlur() ? BlurKernel.resolve(style.radius() * area.scale(), guiScale) : BlurKernel.NONE;
        if (!PLAN.prepare(area.centerX(), area.centerY(), area.extentX(), area.extentY(), area.scissorArea(), kernel, guiScale, target.width, target.height)) return;
        if (passes == null) passes = new BlurPasses();
        passes.render(target, PLAN, area, guiScale);
        usedSinceFrameStart = true;
        lastUseNanos = System.nanoTime();
    }

    private static void onFrameStart() {
        if (passes == null) return;
        if (usedSinceFrameStart) {
            usedSinceFrameStart = false;
            passes.endFrame();
        } else if ((System.nanoTime() - lastUseNanos) > MAX_IDLE_NANOS) {
            close();
        }
    }

    private static void close() {
        if (passes == null) return;
        passes.close();
        passes = null;
    }

}
