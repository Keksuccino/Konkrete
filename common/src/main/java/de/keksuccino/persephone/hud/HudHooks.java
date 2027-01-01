package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.render.HudStrata;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.trace.TraceScope;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinGuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import java.util.HashMap;
import java.util.Map;

/**
 * Gets called by the mixins. Never call this yourself, everything for mods is in {@link HudParts}.
 *
 * <p>All of this runs in the middle of Minecraft's own code. So if something fails in here, it turns itself off for the rest of the session, and the HUD looks like Persephone isn't there.</p>
 */
@ApiStatus.Internal
public final class HudHooks {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Map<Identifier, TraceScope> LAYER_SCOPES = new HashMap<>();

    private static boolean failed;

    private HudHooks() {
    }

    /** Right before Minecraft and all mods start to draw the GUI. */
    public static void beforeGui() {
        run(HudEngine::beginFrame);
    }

    /**
     * Before something gets added to the GUI.
     *
     * @param alwaysVisible see {@link de.keksuccino.persephone.hud.render.DrawnBounds#of}
     * @return False if it must not get added.
     */
    public static boolean onDraw(@NotNull HudStrata target, @NotNull ScreenArea content, boolean alwaysVisible) {
        if (failed) return true;
        try {
            return HudEngine.onDraw(target, content, alwaysVisible);
        } catch (Exception | LinkageError ex) {
            fail(ex);
            return true;
        }
    }

    /**
     * Draws all parts that mods added with {@link HudParts#add}. Every loader registers this as its own HUD layer below the chat.
     */
    public static void drawAddedParts(@NotNull GuiGraphicsExtractor graphics) {
        // NeoForge also draws the layers of mods while the player hides the HUD
        if (Minecraft.getInstance().gui.hud.isHidden()) return;
        // Not with the other failures: if the code of a mod fails, the game has to crash with the name of the part
        CustomHudPart.drawAll(graphics);
    }

    /** After everything that is below the screen. */
    public static void afterHud(@NotNull GuiGraphicsExtractor graphics) {
        run(() -> HudEngine.onHudEnd((HudStrata)((AccessorMixinGuiGraphicsExtractor)graphics).get_guiRenderState_Persephone()));
    }

    /**
     * Before Minecraft checks if the mouse is over something that gets drawn right now.
     *
     * @param mouse gets moved to where it would be if nothing changed the part
     * @return False if the part is invisible.
     */
    public static boolean beforeHoverCheck(@NotNull Vector2f mouse) {
        if (failed) return true;
        try {
            return HudEngine.toOriginalPosition(mouse);
        } catch (Exception | LinkageError ex) {
            fail(ex);
            return true;
        }
    }

    /** Before Minecraft searches the message in the open chat that the player clicked. */
    public static void beforeChatClick(@NotNull ActiveTextCollector texts) {
        run(() -> {
            PartLayout layout = VanillaHudParts.CHAT.state.getLayout();
            if (layout == null) return;
            ActiveTextCollector.Parameters parameters = texts.defaultParameters();
            texts.defaultParameters(parameters.withPose(layout.matrix.mul(parameters.pose(), new Matrix3x2f())));
        });
    }

    // ---------------------------------------- Layers and lists ----------------------------------------

    /**
     * Before a HUD layer gets drawn that somebody registered with Fabric API or NeoForge. Also gets called for the layers of Minecraft.
     *
     * @return Has to get passed to {@link HudTrace#exit(TraceNode)} in a {@code finally} block.
     */
    @Nullable
    public static TraceNode enterLayer(@NotNull Identifier layerId) {
        return HudTrace.enterScope(LAYER_SCOPES.computeIfAbsent(layerId, id -> new TraceScope(new LoaderLayer(id), id.getNamespace(), id.getPath())));
    }

    /** Before Minecraft draws the icon of an effect. */
    public static void onEffect(@NotNull Holder<MobEffect> effect) {
        VanillaLists.onEffect(effect);
    }

    /** Before Minecraft draws the next boss bar. */
    public static void onBossBar() {
        VanillaLists.onBossBar();
    }

    // ---------------------------------------- Rendering ----------------------------------------

    /** Right before vanilla turns everything that got drawn into vertices. Some mods do that more than once per frame. */
    public static void beforeRender(@NotNull GuiRenderState target) {
        run(() -> HudEngine.beforeRender((HudStrata)target));
    }

    public static void afterRender() {
        run(HudEngine::afterRender);
    }

    /** Right before the last time in this frame that the GUI gets rendered. */
    public static void afterGui() {
        run(HudEngine::endFrame);
    }

    private static void run(@NotNull Runnable action) {
        if (failed) return;
        try {
            action.run();
        } catch (Exception | LinkageError ex) {
            fail(ex);
        }
    }

    private static void fail(@NotNull Throwable ex) {
        failed = true;
        HudTrace.stop();
        LOGGER.error("[PERSEPHONE] Something went wrong in the HUD, so all changes of it are turned off until the game restarts!", ex);
    }

    /**
     * What a {@link TraceScope} of a loader layer contains.
     */
    record LoaderLayer(@NotNull Identifier id) {
    }

}
