package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.RenderUtils;
import de.keksuccino.persephone.rendering.shape.CornerRadii;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import de.keksuccino.persephone.rendering.transform.GuiTransform;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Renders GLSL code into an area of the GUI, for example shaders that users write themselves or copy from Shadertoy.
 *
 * <pre>{@code
 * private final GlslShader shader = new GlslShader(GlslCode.of(source));
 *
 * // In every frame
 * this.shader.setUniform("glow", this.hovered ? 1.0F : 0.0F);
 * this.shader.render(graphics, x, y, width, height);
 * for (GlslError error : this.shader.getErrors()) {
 *     // Show it to the user
 * }
 *
 * // When it's not needed anymore
 * this.shader.close();
 * }</pre>
 *
 * <p>The code gets compiled the first time it gets rendered, which can take a moment. Broken code never crashes the game: the shader stays invisible and {@link #getErrors()} tells why.</p>
 *
 * <p><b>Render every {@code GlslShader} only once per frame, and create one for every place that shows it.</b> They can share the same {@link GlslCode}, which only gets compiled once for all of them.
 * If the same shader gets rendered multiple times in a frame, its buffers and {@code iFrame} advance too fast, all places get the uniforms that were set last, and if the places have different sizes,
 * the buffers lose their content all the time.</p>
 *
 * <p>Everything except {@link #close()} has to run in the main thread. All settings can get changed at any time without compiling the code again.</p>
 */
public final class GlslShader implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final GlslCode NO_CODE = GlslCode.builder().build();

    private final GlslTextures textures = new GlslTextures();
    private final GlslUniformValues uniforms = new GlslUniformValues();
    private final GlslRenderer renderer = new GlslRenderer();
    private final GlslClock clock = new GlslClock();
    private final GlslDate date = new GlslDate();
    private final GlslInputUniforms input = new GlslInputUniforms();
    private GlslCode code = NO_CODE;
    private List<GlslError> errors = List.of();
    private float speed = 1.0F;
    private boolean paused;
    private boolean inputEnabled = true;
    private boolean mouseOnlyWhileHeld;
    private boolean failed;
    private int unusedChecks;
    /** Goes up with every call of {@link #close()}, because the resources can only get freed later. */
    private final AtomicInteger closeCount = new AtomicInteger();
    private int freedCloseCount;

    /**
     * Creates a shader without code, which renders nothing until {@link #setCode(GlslCode)} gets called.
     */
    public GlslShader() {
    }

    public GlslShader(@NotNull GlslCode code) {
        this.setCode(code);
    }

    /**
     * Changes the code. Passes with a different source start from the beginning, all other ones just continue. Does nothing if the code is equal to the current one, so this can get called in every frame.
     */
    public void setCode(@NotNull GlslCode code) {
        if (!this.code.equals(code)) this.code = Objects.requireNonNull(code);
    }

    @NotNull
    public GlslCode getCode() {
        return this.code;
    }

    /**
     * Sets one of the textures for {@link GlslInput#TEXTURE_0} to {@link GlslInput#TEXTURE_3}. Textures that are still loading show up as soon as they are ready. The shader never closes the texture.
     *
     * @param slot From 0 to 3.
     * @param texture NULL to remove it. The shader sees the black and purple missing texture then.
     * @throws IndexOutOfBoundsException If there is no such slot.
     */
    public void setTexture(int slot, @Nullable RenderableTexture texture) {
        this.textures.setSlot(slot, texture);
    }

    /**
     * Sets the texture of a {@code uniform sampler2D} with an own name. Textures that are still loading show up as soon as they are ready. The shader never closes the texture.
     *
     * @param sampler The name of the sampler in the code. Doesn't work for {@code iChannel0} to {@code iChannel3}, which show the {@link GlslInput}s of their pass.
     * @param texture NULL to remove it. Samplers without a texture show the same as {@code iChannel0}.
     */
    public void setTexture(@NotNull String sampler, @Nullable RenderableTexture texture) {
        this.textures.setNamed(sampler, texture);
    }

    /**
     * Sets the value of a uniform that the code declares, or that got added with {@link GlslEnvironment.Builder#uniform(String, String)}. The value stays until it gets changed or removed with
     * {@link #removeUniform(String)}, also with new code.
     *
     * <p>Nothing happens if the code doesn't have the uniform. The built-in uniforms, like {@code iTime}, can't get changed.</p>
     *
     * @param values One number for {@code float}, two for {@code vec2} and so on. They get converted if the uniform has a different type, see {@link GlslUniform}.
     */
    public void setUniform(@NotNull String name, float... values) {
        this.uniforms.set(name, values);
    }

    /**
     * Sets the value of an {@code int}, {@code ivec2} and so on. Works the same way as {@link #setUniform(String, float...)}.
     */
    public void setUniform(@NotNull String name, int... values) {
        this.uniforms.set(name, values);
    }

    /**
     * Sets the value of a {@code bool}. Works the same way as {@link #setUniform(String, float...)}.
     */
    public void setUniform(@NotNull String name, boolean value) {
        this.uniforms.set(name, new int[]{value ? 1 : 0});
    }

    /**
     * Forgets the value from {@link #setUniform}. The uniform still exists: the {@link GlslUniformSource} decides about its value again, and without a source, it's 0.
     */
    public void removeUniform(@NotNull String name) {
        this.uniforms.remove(name);
    }

    /**
     * Asks the source in every frame for the values of all uniforms that got no value from {@link #setUniform}.
     *
     * @param source NULL to remove it. Uniforms without a value are 0 then.
     */
    public void setUniformSource(@Nullable GlslUniformSource source) {
        this.uniforms.setSource(source);
    }

    /**
     * How fast the time goes by. 1 is the normal speed, and 0 or less stops it.
     */
    public void setSpeed(float speed) {
        this.speed = Math.max(0.0F, MathUtils.finiteOr(speed, 0.0F));
    }

    /**
     * Stops the time, so {@code iTime} stands still and {@code iTimeDelta} is 0. The shader still gets rendered and still reacts to input.
     *
     * <p>This doesn't freeze shaders that work with buffers, like simulations. {@code iFrame} and the buffers still advance in every frame, so the code of the shader has to stop on its own when
     * {@code iTimeDelta} is 0.</p>
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets {@code iTime} in seconds.
     */
    public void setTime(double seconds) {
        this.clock.setSeconds(MathUtils.finiteOr(seconds, 0.0D));
    }

    /**
     * The time in seconds. It only goes on while the shader gets rendered.
     */
    public double getTime() {
        return this.clock.getSeconds();
    }

    /**
     * Sets the time and the number of the frame to 0 and clears all buffers, like the rewind button on Shadertoy.
     */
    public void restart() {
        this.close();
        this.setTime(0.0D);
    }

    /**
     * If the shader can see the mouse and the keyboard. Active by default.
     */
    public void setInputEnabled(boolean enabled) {
        this.inputEnabled = enabled;
    }

    /**
     * If the position in {@code iMouse} only changes while the left mouse button is held, like on Shadertoy. By default, it always changes.
     */
    public void setMouseOnlyWhileHeld(boolean onlyWhileHeld) {
        this.mouseOnlyWhileHeld = onlyWhileHeld;
    }

    /**
     * What was wrong when the GPU rendered the shader the last time. Empty if everything worked, or if it never got rendered.
     *
     * <p>{@code render} only collects the shader, and the GPU renders it later in the frame. So right after {@code render}, the errors still belong to the last frame, and the ones of new code show up
     * one frame later. Use {@link GlslCode#check()} to check code right away and without rendering it.</p>
     */
    @NotNull
    public List<GlslError> getErrors() {
        return this.errors;
    }

    /**
     * How many frames the image already rendered, like {@code iFrame}.
     */
    public int getFrameCount() {
        return this.renderer.getFrameCount();
    }

    /**
     * Renders the shader into the area, with full opacity and sharp corners. Has to get called in every frame that shows the shader.
     *
     * @see #render(GuiGraphicsExtractor, float, float, float, float, float, CornerRadii)
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height) {
        this.render(graphics, x, y, width, height, 1.0F, CornerRadii.NONE);
    }

    /**
     * Renders the shader into the area. Has to get called in every frame that shows the shader. The current pose and scissor apply, but shaders can't get rotated, so the area only moves and scales in
     * rotated poses.
     *
     * <p>Buffers are as big as the area. If its size changes, also because of the pose or the GUI scale, they start again without content. So don't animate the size of shaders that need their
     * buffers.</p>
     *
     * @param opacity From 0 to 1. Shaders with a {@code mainImage} fade on their own. Shaders with a {@code main} have to multiply their alpha with the uniform {@code mcOpacity}, which can have
     * another prefix, see {@link GlslEnvironment}. Without {@linkplain GlslCode.Builder#blending(boolean) blending}, shaders can't fade.
     * @param cornerRadii In GUI units. The code gets compiled once more the first time it has round corners.
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float opacity, @NotNull CornerRadii cornerRadii) {
        if (this.code.isEmpty()) {
            this.errors = List.of();
            return;
        }
        if (!(width > 0.0F) || !(height > 0.0F)) return;
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle scissor = GuiElements.getScissor(graphics);
        ScreenRectangle bounds = GlslArea.getBounds(pose, x, y, width, height, scissor);
        if (bounds == null) return;
        GuiElements.add(graphics, new GlslRenderAction(this, this.closeCount.get(), pose, x, y, width, height, MathUtils.clamp01(opacity), cornerRadii, graphics.partialTicks(), scissor, bounds));
    }

    /**
     * Renders everything right now. Gets called while the GPU renders the GUI.
     */
    void renderNow(@NotNull GlslRenderAction action) {
        // The shader got closed after the GUI collected what it wants to render
        if (action.closeCount() != this.closeCount.get()) return;
        this.freeIfClosed();
        try {
            this.errors = this.tryRender(action);
            this.failed = false;
        } catch (RuntimeException | LinkageError ex) {
            // It will most likely fail again in every frame
            if (!this.failed) LOGGER.error("[PERSEPHONE] Failed to render a GLSL shader!", ex);
            this.failed = true;
            this.errors = List.of(new GlslError(GlslPass.IMAGE, 0, "The shader failed to render: " + ex));
        }
    }

    @NotNull
    private List<GlslError> tryRender(@NotNull GlslRenderAction action) {
        RenderTarget screen = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        GpuTextureView output = Objects.requireNonNull(screen.getColorTextureView());
        double guiScale = GuiScale.get();
        GlslArea area = GlslArea.create(action.pose(), action.x(), action.y(), action.width(), action.height(), action.scissor(), guiScale, screen.width, screen.height);
        if (area == null) return this.errors;

        this.unusedChecks = 0;
        GlslShaders.add(this);
        CornerRadii cornerRadii = action.cornerRadii().scale(GuiTransform.of(action.pose()).scale() * (float)guiScale).clamp(area.width(), area.height());
        List<GlslError> errors = this.renderer.prepare(this.code, RenderUtils.isVulkanActive(), !cornerRadii.isNone(), output);
        if (!errors.isEmpty()) return errors;

        this.clock.update(System.nanoTime(), this.speed, this.paused);
        this.date.update(System.currentTimeMillis(), ZoneId::systemDefault);
        this.updateInput(area);
        this.textures.update();
        GlslFrame frame = new GlslFrame(area, this.clock, this.date, this.input, this.mouseOnlyWhileHeld, action.opacity(), cornerRadii, action.partialTick());
        this.renderer.render(this.code, frame, this.textures, this.uniforms, output);
        return List.of();
    }

    private void updateInput(@NotNull GlslArea area) {
        if (this.inputEnabled) GlslInputTracker.INSTANCE.syncButtons();
        this.input.update(this.inputEnabled ? GlslInputTracker.INSTANCE : null, area, MouseInput.getX(), MouseInput.getY());
    }

    /**
     * Has to get called again and again.
     *
     * @return If the shader didn't get rendered since the given number of calls.
     */
    boolean isUnusedSince(int checks) {
        return ++this.unusedChecks > checks;
    }

    /**
     * Frees everything on the GPU at the start of the next frame. Works in every thread, and closing it again does nothing.
     *
     * <p>The shader can still get rendered after that. The time and all settings stay the same, but the number of the frame starts with 0 again and all buffers are empty.
     * Shaders that don't get rendered for a few seconds close themselves, so nothing bad happens if this gets forgotten.</p>
     */
    @Override
    public void close() {
        this.closeCount.incrementAndGet();
        TextureReleaser.run(this::freeIfClosed);
    }

    private void freeIfClosed() {
        int count = this.closeCount.get();
        if (count == this.freedCloseCount) return;
        this.freedCloseCount = count;
        this.free();
    }

    /**
     * Frees everything right now. Never call this while the GUI still wants to render the shader.
     */
    void free() {
        GlslShaders.remove(this);
        this.renderer.close();
        this.clock.stop();
        this.input.reset();
    }

}
