package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.shape.CornerRadii;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * The values of the built-in uniforms in a single frame. They are the same in all passes, except for the ones that belong to the images of the pass.
 *
 * @param cornerRadii In pixels.
 */
record GlslFrame(@NotNull GlslArea area, @NotNull GlslClock clock, @NotNull GlslDate date, @NotNull GlslInputUniforms input, boolean mouseOnlyWhileHeld, float opacity, @NotNull CornerRadii cornerRadii) {

    /** Only shaders that render sound need it, but some copy it into their code. It's the value that Shadertoy uses. */
    private static final float SAMPLE_RATE = 44100.0F;

    /**
     * @param target Only contains zeros.
     */
    void write(@NotNull ByteBuffer target, @NotNull GlslPassState pass) {
        this.writePass(target, pass);
        this.writeArea(target);
        this.writeTime(target);
        this.date.write(target);
        this.input.write(target, this.area, this.mouseOnlyWhileHeld);
        this.writeGame(target);
        GlslBuiltIn.OPACITY.put(target, this.opacity);
    }

    private void writePass(@NotNull ByteBuffer target, @NotNull GlslPassState pass) {
        // Buffers always render the whole area, and nothing else is in their image
        if (pass.getPass().isBuffer()) {
            GlslBuiltIn.RENDER_AREA.put(target, 0.0F, 0.0F, this.area.width(), this.area.height());
            GlslBuiltIn.RENDER_TARGET_SIZE.put(target, this.area.width(), this.area.height());
        } else {
            GlslBuiltIn.RENDER_AREA.put(target, this.area.visibleX(), this.area.visibleY(), this.area.visibleWidth(), this.area.visibleHeight());
            GlslBuiltIn.RENDER_TARGET_SIZE.put(target, this.area.screenWidth(), this.area.screenHeight());
            GlslBuiltIn.AREA_OFFSET.put(target, this.area.x(), this.area.y());
            GlslBuiltIn.AREA_POSITION.put(target, this.area.x(), this.area.y());
            GlslBuiltIn.AREA_TOP_LEFT.put(target, this.area.x(), this.area.top());
        }
        GlslBuiltIn.FRAME.putInt(target, pass.getFrame());
        GlslTexture[] channels = pass.getChannels();
        for (int i = 0; i < channels.length; i++) {
            int width = channels[i].width();
            int height = channels[i].height();
            GlslBuiltIn.CHANNEL_RESOLUTION.putElement(target, i, width, height, ((width > 0) && (height > 0)) ? 1.0F : 0.0F);
        }
    }

    private void writeArea(@NotNull ByteBuffer target) {
        GlslBuiltIn.RESOLUTION.put(target, this.area.width(), this.area.height(), 1.0F);
        GlslBuiltIn.AREA_SIZE.put(target, this.area.width(), this.area.height());
        GlslBuiltIn.SCREEN_SIZE.put(target, this.area.screenWidth(), this.area.screenHeight());
        GlslBuiltIn.GUI_SCALE.put(target, (float)this.area.guiScale());
    }

    private void writeTime(@NotNull ByteBuffer target) {
        float time = (float)this.clock.getSeconds();
        GlslBuiltIn.TIME.put(target, time);
        GlslBuiltIn.TIME_DELTA.put(target, this.clock.getFrameSeconds());
        for (int i = 0; i < GlslCode.CHANNEL_COUNT; i++) {
            GlslBuiltIn.CHANNEL_TIME.putElement(target, i, time);
        }
        GlslBuiltIn.SAMPLE_RATE.put(target, SAMPLE_RATE);
    }

    private void writeGame(@NotNull ByteBuffer target) {
        Minecraft minecraft = Minecraft.getInstance();
        // The game needs a second to count its frames
        int fps = minecraft.getFps();
        GlslBuiltIn.FRAME_RATE.put(target, (fps > 0) ? fps : this.clock.getFrameRate());
        writeTicks(target, minecraft.getDeltaTracker());
        GlslBuiltIn.IN_WORLD.putInt(target, (minecraft.level != null) ? 1 : 0);
        GlslBuiltIn.IS_PAUSED.putInt(target, minecraft.isPaused() ? 1 : 0);
    }

    static void writeTicks(@NotNull ByteBuffer target, @NotNull DeltaTracker deltaTracker) {
        // Not GuiGraphicsExtractor.partialTicks(), because despite its name, that's the time since the last frame. With false, the value would always be 1 while "/tick freeze" is active, although
        // players and the GUI still tick then.
        GlslBuiltIn.PARTIAL_TICK.put(target, deltaTracker.getGameTimeDeltaPartialTick(true));
        GlslBuiltIn.GAME_DELTA_TICKS.put(target, deltaTracker.getGameTimeDeltaTicks());
        GlslBuiltIn.REALTIME_DELTA_TICKS.put(target, deltaTracker.getRealtimeDeltaTicks());
    }

    void writeCornerRadii(@NotNull ByteBuffer target, int position) {
        target.putFloat(position, this.cornerRadii.topLeft());
        target.putFloat(position + 4, this.cornerRadii.topRight());
        target.putFloat(position + 8, this.cornerRadii.bottomRight());
        target.putFloat(position + 12, this.cornerRadii.bottomLeft());
    }

}
