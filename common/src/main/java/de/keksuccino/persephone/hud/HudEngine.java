package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.render.DrawnBounds;
import de.keksuccino.persephone.hud.render.HudStrata;
import de.keksuccino.persephone.hud.render.HudStratum;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Follows the HUD through a frame, and applies all changes.
 *
 * <ol>
 *     <li>{@link #beginFrame()} finds out which parts look different in this frame.</li>
 *     <li>While Minecraft and the mods draw, {@link #onDraw} gets everything they draw, and finds the part it belongs to with the help of {@link HudTrace}. Hidden things don't get any further. Things that look
 *     different get their own layers, so they can get changed without touching anything else.</li>
 *     <li>{@link #beforeRender} runs when everything is there, so now it's known how big all parts are. It calculates where they have to be, and gives this to the layers.</li>
 *     <li>While vanilla turns the layers into vertices, {@link de.keksuccino.persephone.hud.render.HudVertices} changes them.</li>
 * </ol>
 *
 * <p>So the code of the mods always runs, and always sees the HUD how it would be without any changes. Without changes, the GUI gets exactly the same as without Persephone.</p>
 */
final class HudEngine {

    /** These mods draw the HUD only every few frames and keep the picture in between. So something that isn't drawn right now isn't gone. */
    private static final boolean PARTS_SKIP_FRAMES = Services.PLATFORM.isModLoaded("gnetum") || Services.PLATFORM.isModLoaded("exordium");
    private static final long MAX_SKIP_TIME = 500L;
    /** The longest step that an animation makes at once. Without this, it would be over after the game froze for a moment. */
    private static final float MAX_FRAME_SECONDS = 0.1F;

    private static int frame;
    /** The last frame that is completely drawn. */
    private static int completedFrame;
    private static long time;
    /** Goes up every time something could be at another place. */
    private static int layoutVersion;
    private static int drawOrder;

    private static boolean drawing;
    /** While vanilla turns texts and items into textures, which adds them to the layers again. */
    private static boolean rendering;
    /** While a mod draws own content for a part. */
    private static boolean painting;

    /** All parts that are different in the current frame. If this is empty, nothing has to happen. */
    private static final List<PartState> CHANGED_PARTS = new ArrayList<>();
    /** The ones of them that have another place in the order. */
    private static final List<PartState> ORDERED_PARTS = new ArrayList<>();
    /** What belongs to which part, if another mod keeps what got drawn and adds it again later. */
    @Nullable
    private static final Map<Object, PartState> KEPT_DRAWS = PARTS_SKIP_FRAMES ? new IdentityHashMap<>() : null;
    /** The last layer of the HUD. Everything after it is above the screen. */
    @Nullable
    private static HudStratum lastHudStratum;

    static {
        PartLoader.load();
    }

    private HudEngine() {
    }

    static long getTime() {
        return time;
    }

    static int getFrame() {
        return frame;
    }

    static int getLayoutVersion() {
        return layoutVersion;
    }

    /**
     * True if something that got drawn in this frame, or at this time, is still there.
     */
    static boolean isRecent(int contentFrame, long contentTime) {
        return (contentFrame > 0) && ((contentFrame >= completedFrame) || (PARTS_SKIP_FRAMES && ((time - contentTime) < MAX_SKIP_TIME)));
    }

    /**
     * True while the HUD gets drawn, so nobody knows yet where the parts of this frame are.
     */
    static boolean isCollecting(int contentFrame) {
        return drawing && !rendering && (contentFrame == frame);
    }

    /**
     * Moves a point of the screen back to where it would be if nothing changed the part that gets drawn right now. Code of Minecraft and mods can only compare such a point with what it draws.
     *
     * @return False if the part is invisible.
     */
    static boolean toOriginalPosition(@NotNull Vector2f point) {
        if (!drawing || rendering || painting || CHANGED_PARTS.isEmpty() || !HudTrace.isTracing()) return true;
        PartState state = PartResolver.getCurrentPart();
        if (state == null) return true;
        state.prepare(frame);
        if (state.dropped) return false;
        PartState group = state.group;
        return (group == null) || (group.getLayout() == null) || group.transform.toOriginalPosition(point);
    }

    // ---------------------------------------- Start of the frame ----------------------------------------

    static void beginFrame() {
        long now = Util.getMillis();
        float passedSeconds = Math.min(MAX_FRAME_SECONDS, (now - time) / 1000.0F);
        time = now;
        frame++;
        layoutVersion++;
        drawOrder = 0;
        drawing = true;
        rendering = false;
        painting = false;
        lastHudStratum = null;
        if (KEPT_DRAWS != null) KEPT_DRAWS.clear();
        // These can create changes, so they come first
        PartRegistry.runFoundListeners();
        OwnScreens.update();
        for (HudChange change : PartRegistry.getChanges()) change.update(passedSeconds);
        updateChangedParts();
        // And these want to know what the changes do in this frame
        PartRegistry.runChangeListeners();
        HudTrace.start();
    }

    private static void updateChangedParts() {
        for (PartState state : CHANGED_PARTS) {
            state.activeChanges.clear();
            state.separate = false;
            state.replaced = false;
        }
        CHANGED_PARTS.clear();
        ORDERED_PARTS.clear();
        for (HudPart part : PartRegistry.getAll()) {
            PartState state = part.state;
            if (state.changes.isEmpty() && (state.custom == null)) continue;
            updateChangedPart(state);
        }
        // The other part needs own layers too. Otherwise, there would be no place right above or below it.
        for (PartState state : ORDERED_PARTS) {
            HudPart other = getOrder(state).other();
            if ((other == null) || other.state.separate) continue;
            other.state.separate = true;
            if (!CHANGED_PARTS.contains(other.state)) CHANGED_PARTS.add(other.state);
        }
    }

    private static void updateChangedPart(@NotNull PartState state) {
        boolean painters = false;
        if (!OwnScreens.isShowingEditorOf(state)) {
            for (HudChange change : state.changes) {
                if (change.hasActivePainters()) {
                    painters = true;
                    state.replaced |= change.painterInstead != null;
                }
                ActiveChange active = change.getActive();
                if (active != null) state.activeChanges.add(active);
            }
        }
        state.needed = (state.neededWhile != null) && state.neededWhile.getAsBoolean();
        CustomHudPart custom = state.custom;
        state.separate = painters || !state.activeChanges.isEmpty() || ((custom != null) && custom.needsOwnLayers());
        if (!state.separate) return;
        CHANGED_PARTS.add(state);
        if (getOrder(state) != null) ORDERED_PARTS.add(state);
    }

    /**
     * Returns the last thing that somebody said about the order of a part, or NULL if nobody did.
     */
    @Nullable
    private static HudChange.Order getOrder(@NotNull PartState state) {
        for (ActiveChange change : state.activeChanges.reversed()) if (change.to().order() != null) return change.to().order();
        CustomHudPart custom = state.custom;
        return (custom != null) ? custom.getOrder() : null;
    }

    // ---------------------------------------- Drawing ----------------------------------------

    /**
     * Gets called for everything that gets drawn to the GUI, right before vanilla adds it to the current layer.
     *
     * @param alwaysVisible see {@link DrawnBounds#of}
     * @return False if it must not get drawn.
     */
    static boolean onDraw(@NotNull HudStrata target, @NotNull ScreenArea content, boolean alwaysVisible) {
        if (!drawing || rendering || painting || !HudTrace.isTracing()) return true;
        ScreenRectangle area = DrawnBounds.of(content, alwaysVisible, PartState.getScreenWidth(), PartState.getScreenHeight());
        // Vanilla ignores things that are completely outside of their scissor
        if (area == null) return true;
        PartState state = (KEPT_DRAWS != null) ? getKeptPart(content, area) : PartResolver.getDrawnPart(area);
        if (state == null) {
            if (!CHANGED_PARTS.isEmpty()) useLayerOf(target, null);
            return true;
        }
        state.addContent(frame, area, DrawnBounds.isVague(content, PartState.getScreenWidth(), PartState.getScreenHeight()), drawOrder++);
        if (CHANGED_PARTS.isEmpty()) return true;
        state.prepare(frame);
        if (!state.hidden) useLayerOf(target, state.group);
        return !state.dropped;
    }

    @Nullable
    private static PartState getKeptPart(@NotNull Object content, @NotNull ScreenRectangle area) {
        PartState known = KEPT_DRAWS.get(content);
        if (known != null) return known;
        PartState state = PartResolver.getDrawnPart(area);
        if (state != null) KEPT_DRAWS.put(content, state);
        return state;
    }

    /**
     * Makes sure that the next content goes into a layer where everything belongs to the same part.
     *
     * @param group NULL for everything that stays as it is
     */
    private static void useLayerOf(@NotNull HudStrata target, @Nullable PartState group) {
        HudStratum last = target.getStrata_Persephone().getLast();
        if (last.getOwner_Persephone() == group) return;
        // The layer of a replaced part is empty too, but it keeps the place for what gets drawn instead
        boolean placeholder = (last.getOwner_Persephone() instanceof PartState owner) && owner.replaced;
        if (!last.isEmpty_Persephone() || placeholder) {
            target.nextStratum_Persephone();
            last = target.getStrata_Persephone().getLast();
        }
        last.setOwner_Persephone(group);
    }

    /**
     * Gets called when the whole HUD below the screen got drawn.
     */
    static void onHudEnd(@NotNull HudStrata target) {
        if (!drawing || ORDERED_PARTS.isEmpty()) return;
        // Otherwise, things that are above the screen could be in the same layer
        useLayerOf(target, null);
        lastHudStratum = target.getStrata_Persephone().getLast();
        target.nextStratum_Persephone();
    }

    // ---------------------------------------- Rendering ----------------------------------------

    /**
     * Gets called right before vanilla renders the GUI. Some mods do this more than once in a frame, and only with some parts of the HUD.
     */
    static void beforeRender(@NotNull HudStrata target) {
        if (!drawing) return;
        rendering = true;
        layoutVersion++;
        if (!CHANGED_PARTS.isEmpty()) applyChanges(target);
        // Mods that render the GUI more than once in a frame use own targets for that
        if ((target == Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState) && HudDebugView.isOn()) drawDebugView(target);
    }

    private static void applyChanges(@NotNull HudStrata target) {
        List<HudStratum> strata = target.getStrata_Persephone();
        int blurIndex = target.getFirstStratumAfterBlur_Persephone();
        HudStratum firstAfterBlur = (blurIndex < strata.size()) ? strata.get(blurIndex) : null;
        for (PartState state : CHANGED_PARTS) drawOwnContent(target, strata, state);
        for (PartState state : ORDERED_PARTS) applyOrder(strata, state);
        if (firstAfterBlur != null) target.setFirstStratumAfterBlur_Persephone(strata.indexOf(firstAfterBlur));
        for (HudStratum stratum : strata) {
            if (!(stratum.getOwner_Persephone() instanceof PartState state) || (state.getLayout() == null)) continue;
            if (!state.transform.isIdentity()) stratum.setTransform_Persephone(state.transform);
        }
    }

    static void afterRender() {
        rendering = false;
        lastHudStratum = null;
    }

    static void endFrame() {
        if (!drawing) return;
        drawing = false;
        completedFrame = frame;
        HudTrace.stop();
        PartResolver.endFrame(frame);
        PartStorage.update(time);
        layoutVersion++;
    }

    // ---------------------------------------- Own content ----------------------------------------

    private static void drawOwnContent(@NotNull HudStrata target, @NotNull List<HudStratum> strata, @NotNull PartState state) {
        if (state.changes.isEmpty() || state.hidden || OwnScreens.isShowingEditorOf(state)) return;
        for (HudChange change : state.changes) {
            if (!change.hasActivePainters()) continue;
            int first = findFirst(strata, state);
            if (first < 0) return;
            if (change.painterInstead != null) insertContent(target, strata, state, change, change.painterInstead, first);
            if (change.painterBehind != null) insertContent(target, strata, state, change, change.painterBehind, findFirst(strata, state));
            if (change.painterInFront != null) insertContent(target, strata, state, change, change.painterInFront, findLast(strata, state) + 1);
        }
    }

    private static void drawDebugView(@NotNull HudStrata target) {
        target.nextStratum_Persephone();
        painting = true;
        try {
            HudDebugView.draw(createGraphics(target));
        } finally {
            painting = false;
        }
    }

    @NotNull
    private static GuiGraphicsExtractor createGraphics(@NotNull HudStrata target) {
        Minecraft minecraft = Minecraft.getInstance();
        return new GuiGraphicsExtractor(minecraft, (GuiRenderState)target, (int)minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), (int)minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
    }

    private static void insertContent(@NotNull HudStrata target, @NotNull List<HudStratum> strata, @NotNull PartState state, @NotNull HudChange change, @NotNull HudChange.Painter painter, int index) {
        int oldSize = strata.size();
        target.nextStratum_Persephone();
        var area = state.getOriginalAreaOrNothing();
        GuiGraphicsExtractor graphics = createGraphics(target);
        graphics.pose().translate(area.x(), area.y());
        painting = true;
        try {
            painter.paint(graphics, area.width(), area.height());
        } catch (Exception ex) {
            change.onPainterFailure(ex);
        } finally {
            painting = false;
        }
        List<HudStratum> added = strata.subList(oldSize, strata.size());
        List<HudStratum> content = new ArrayList<>(added);
        added.clear();
        for (HudStratum stratum : content) stratum.setOwner_Persephone(state);
        strata.addAll(Math.min(index, strata.size()), content);
    }

    // ---------------------------------------- Order ----------------------------------------

    private static void applyOrder(@NotNull List<HudStratum> strata, @NotNull PartState state) {
        HudChange.Order order = getOrder(state);
        int first = findFirst(strata, state);
        if (first < 0) return;
        List<HudStratum> own = new ArrayList<>();
        strata.removeIf(stratum -> {
            boolean owned = isOwnedBy(stratum, state);
            if (owned) own.add(stratum);
            return owned;
        });
        int index;
        if (order.other() == null) {
            int end = (lastHudStratum != null) ? strata.indexOf(lastHudStratum) + 1 : strata.size();
            index = order.above() ? end : 0;
        } else {
            index = order.above() ? findLast(strata, order.other().state) + 1 : findFirst(strata, order.other().state);
            // The other part isn't there right now, so this one stays where it was
            if ((index < 0) || (order.above() && (index == 0))) index = Math.min(first, strata.size());
        }
        strata.addAll(index, own);
    }

    private static int findFirst(@NotNull List<HudStratum> strata, @NotNull PartState state) {
        for (int i = 0; i < strata.size(); i++) if (isOwnedBy(strata.get(i), state)) return i;
        return -1;
    }

    private static int findLast(@NotNull List<HudStratum> strata, @NotNull PartState state) {
        for (int i = strata.size() - 1; i >= 0; i--) if (isOwnedBy(strata.get(i), state)) return i;
        return -1;
    }

    private static boolean isOwnedBy(@NotNull HudStratum stratum, @NotNull PartState state) {
        return (stratum.getOwner_Persephone() instanceof PartState owner) && owner.isPartOf(state);
    }

}
