package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.render.PartTransform;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Everything that Persephone knows about a {@link HudPart}, and what happens with it in the current frame. Only the main thread uses this, except for the fields that say something else.
 */
final class PartState {

    private static final int NEVER = -1;
    /** The first frame has the number 1. */
    private static final int BEFORE_START = 0;
    private static final GuiArea NOTHING = new GuiArea(0.0F, 0.0F, 0.0F, 0.0F);

    final HudPart part;

    // ---------------------------------------- What it is ----------------------------------------

    // Every thread can read these

    /** NULL if the part doesn't exist. */
    @Nullable
    volatile HudPart.Origin origin;
    @Nullable
    volatile HudPart parent;
    /** Gets replaced and never changed. */
    volatile List<HudPart> children = List.of();
    /** NULL if it's the mod from the ID. */
    @Nullable
    volatile String drawingModId;
    @Nullable
    volatile CustomHudPart custom;
    /** What the mod calls it, which is a translation key, a text, or a text component. NULL if the mod says nothing about that. */
    @Nullable
    volatile Object givenName;
    /** The code that draws the part, for the {@link HudDebugView}. */
    final List<TraceNode> codePaths = new ArrayList<>();
    /** True if the code of the part runs inside of another part, but both have nothing to do with each other. */
    boolean independent;
    /** True if the content moves a bit all the time, like hearts that shake. */
    boolean shakes;
    /** Nothing can hide the part while this is TRUE, because the player needs it. NULL for most parts. */
    @Nullable
    BooleanSupplier neededWhile;
    /** True if the content never is at another place than this one. Only for parts without own content. */
    @Nullable
    FixedArea fixedArea;

    // ---------------------------------------- Changes ----------------------------------------

    /** In the order they apply. Gets replaced and never changed, so every thread can read it. */
    volatile List<HudChange> changes = List.of();
    /** What the changes do in the current frame. */
    final List<ActiveChange> activeChanges = new ArrayList<>();
    final PartTransform transform = new PartTransform();
    private final PartLayout layout = new PartLayout();
    /** True if nothing can hide the part right now, see {@link #neededWhile}. */
    boolean needed;
    /** True if the content needs own strata in this frame, because it looks different, or because something else has to get placed right above or below it. */
    boolean separate;
    /** True if something gets drawn instead of the content. */
    boolean replaced;

    // ---------------------------------------- Current frame ----------------------------------------

    private int preparedFrame = NEVER;
    /** This part or its closest parent that is {@link #separate}, or NULL if everything stays as it is. */
    @Nullable
    PartState group;
    /** True if the content must not get drawn. */
    boolean dropped;
    /** True if the part or one of its parents is hidden. */
    boolean hidden;

    /** When the part had content for the last time. */
    private int contentFrame = NEVER;
    private long contentTime;
    /** Where its content was at this time. */
    private DrawnArea content = new DrawnArea();
    /** The same for the time before that. While the HUD gets drawn, {@link #content} isn't complete yet. */
    private DrawnArea previousContent = new DrawnArea();
    private boolean hasPreviousContent;
    /** Counts up in every frame, so this tells which part got drawn first. */
    int drawOrder;
    @Nullable
    private ShakeFilter shakeFilter;

    private int layoutVersion = NEVER;
    private boolean layoutRunning;

    PartState(@NotNull HudPart part) {
        this.part = part;
    }

    static int getScreenWidth() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    static int getScreenHeight() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    @Nullable
    PartState getParent() {
        HudPart parent = this.parent;
        return (parent != null) ? parent.state : null;
    }

    boolean isPartOf(@NotNull PartState other) {
        for (PartState state = this; state != null; state = state.getParent()) if (state == other) return true;
        return false;
    }

    // ---------------------------------------- Drawing ----------------------------------------

    /**
     * Finds out what happens with the content of the part in this frame, which also depends on its parents.
     */
    void prepare(int frame) {
        if (this.preparedFrame == frame) return;
        this.preparedFrame = frame;
        PartState parent = this.getParent();
        if (parent != null) parent.prepare(frame);
        this.hidden = ((parent != null) && parent.hidden) || this.isHiddenByOwnChanges();
        this.dropped = this.hidden || this.replaced || ((parent != null) && parent.dropped);
        this.group = this.separate ? this : ((parent != null) ? parent.group : null);
    }

    /**
     * Forgets everything about the content, because the code that drew it belongs to another part now.
     */
    void clearContent() {
        this.codePaths.clear();
        this.contentFrame = NEVER;
        this.hasPreviousContent = false;
    }

    /**
     * @param vague see {@link de.keksuccino.persephone.hud.render.DrawnBounds#isVague}
     */
    void addContent(int frame, @NotNull ScreenRectangle area, boolean vague, int order) {
        if (this.contentFrame == frame) {
            if (!vague) this.content.add(area);
            return;
        }
        DrawnArea oldContent = this.previousContent;
        this.previousContent = this.content;
        this.hasPreviousContent = this.contentFrame != NEVER;
        this.content = oldContent;
        if (vague) this.content.startVague(area, getScreenWidth(), getScreenHeight());
        else this.content.start(area.left(), area.top(), area.right(), area.bottom(), getScreenWidth(), getScreenHeight());
        this.contentFrame = frame;
        this.contentTime = HudEngine.getTime();
        this.drawOrder = order;
    }

    // ---------------------------------------- Place ----------------------------------------

    /**
     * True if a change hides the part or one of its parents, no matter if it's there right now.
     */
    boolean isHidden() {
        PartState parent = this.getParent();
        return ((parent != null) && parent.isHidden()) || this.isHiddenByOwnChanges();
    }

    private boolean isHiddenByOwnChanges() {
        return !this.activeChanges.isEmpty() && !this.needed && PartLayout.isHidden(this.activeChanges);
    }

    /**
     * True if something about this part or one of its parents is different right now.
     */
    boolean isChanged() {
        PartState parent = this.getParent();
        return !this.activeChanges.isEmpty() || ((parent != null) && parent.isChanged());
    }

    /**
     * True if the part draws something itself, and doesn't only group other parts.
     */
    boolean hasOwnContent() {
        return this.contentFrame != NEVER;
    }

    /**
     * True if the part or one of its children drew something since the game started.
     */
    boolean wasDrawn() {
        if (this.contentFrame > BEFORE_START) return true;
        for (HudPart child : this.children) if (child.state.wasDrawn()) return true;
        return false;
    }

    /**
     * True if the part drew something itself in the current frame.
     */
    boolean hasContentIn(int frame) {
        return this.contentFrame == frame;
    }

    /**
     * True if the part or one of its children drew something in the current frame.
     */
    boolean isDrawnIn(int frame) {
        if (this.contentFrame == frame) return true;
        for (HudPart child : this.children) if (child.state.isDrawnIn(frame)) return true;
        return false;
    }

    /**
     * True if the part or one of its children had content in the last complete frame.
     */
    boolean isDrawn() {
        if (HudEngine.isRecent(this.contentFrame, this.contentTime)) return true;
        for (HudPart child : this.children) if (child.state.isDrawn()) return true;
        return false;
    }

    /**
     * Where the part would be without changes, or where it was for the last time.
     *
     * @return NULL if it never had content.
     */
    @Nullable
    GuiArea getOriginalArea() {
        CustomHudPart custom = this.custom;
        return (custom != null) ? custom.getPlacedArea(this.getContentArea()) : this.getArea(true);
    }

    /**
     * Same as {@link #getOriginalArea()}, but without everything that mods draw there.
     */
    @Nullable
    GuiArea getVanillaArea() {
        return this.getArea(false);
    }

    @Nullable
    private GuiArea getArea(boolean withMods) {
        if (this.fixedArea != null) return this.fixedArea.get(getScreenWidth(), getScreenHeight(), this.getChildrenArea(withMods));
        GuiArea content = this.getContentArea();
        if (this.contentFrame > BEFORE_START) return content;
        // Where the children really are is better than where the part is most of the time
        GuiArea children = this.getChildrenArea(withMods);
        return (children != null) ? children : content;
    }

    @Nullable
    private GuiArea getContentArea() {
        if (this.contentFrame == NEVER) return null;
        DrawnArea drawn = this.getCompleteContent();
        // Own parts get placed later, so it doesn't matter if they get drawn outside of the screen
        GuiArea area = (this.custom != null) ? drawn.toGuiArea() : drawn.toVisibleGuiArea();
        if (this.shakes) {
            if (this.shakeFilter == null) this.shakeFilter = new ShakeFilter();
            area = this.shakeFilter.filter(area, this.contentTime);
        }
        return drawn.moveToScreen(area, getScreenWidth(), getScreenHeight());
    }

    @NotNull
    private DrawnArea getCompleteContent() {
        return (this.hasPreviousContent && HudEngine.isCollecting(this.contentFrame)) ? this.previousContent : this.content;
    }

    /**
     * The area around all children, where the ones that aren't there right now only count if none of them is.
     */
    @Nullable
    private GuiArea getChildrenArea(boolean withMods) {
        boolean drawn = false;
        for (HudPart child : this.children) if (withMods || (child.getOrigin() == HudPart.Origin.VANILLA)) drawn |= child.state.isDrawn();
        GuiArea result = null;
        for (HudPart child : this.children) {
            if (!withMods && (child.getOrigin() != HudPart.Origin.VANILLA)) continue;
            if (drawn && !child.state.isDrawn()) continue;
            GuiArea area = withMods ? child.state.getOriginalArea() : child.state.getVanillaArea();
            if (area == null) continue;
            result = (result == null) ? area : union(result, area);
        }
        return result;
    }

    @NotNull
    static GuiArea union(@NotNull GuiArea first, @NotNull GuiArea second) {
        float x = Math.min(first.x(), second.x());
        float y = Math.min(first.y(), second.y());
        return new GuiArea(x, y, Math.max(first.right(), second.right()) - x, Math.max(first.bottom(), second.bottom()) - y);
    }

    /**
     * Uses a place from an earlier session, until the part gets drawn.
     */
    void setPlace(@NotNull PartPlace place) {
        if (this.contentFrame > BEFORE_START) return;
        this.contentFrame = BEFORE_START;
        this.content.start(place.x(), place.y(), place.x() + place.width(), place.y() + place.height(), place.screenWidth(), place.screenHeight());
    }

    /**
     * Returns the place that {@link #setPlace} needs to show the part at the same position after a restart, or NULL if it never had content.
     */
    @Nullable
    PartPlace getPlace() {
        return (this.contentFrame != NEVER) ? this.content.toPlace() : null;
    }

    boolean isFullscreen() {
        if (this.contentFrame == NEVER) return false;
        if (this.origin == HudPart.Origin.VANILLA) {
            // Minecraft builds some of its effects out of more than one piece. What mods add to them doesn't make them smaller.
            GuiArea area = this.getVanillaArea();
            return (area != null) && DrawnArea.isFullscreen(area, getScreenWidth(), getScreenHeight());
        }
        return this.getCompleteContent().isFullscreen();
    }

    // ---------------------------------------- Result ----------------------------------------

    /**
     * Returns where the part ends up and how it looks like. The calculation only runs again if something could be different.
     *
     * @return NULL if the part never had content, or if it's already getting calculated. That happens if two parts are placed next to each other.
     */
    @Nullable
    PartLayout getLayout() {
        if (this.layoutRunning) return null;
        int version = HudEngine.getLayoutVersion();
        if (this.layoutVersion == version) return this.layout;
        GuiArea original = this.getOriginalArea();
        if (original == null) return null;
        this.layoutRunning = true;
        try {
            PartState parent = this.getParent();
            PartLayout parentLayout = (parent != null) ? parent.getLayout() : null;
            this.layout.calculate(original, this.activeChanges, parentLayout, !this.needed, getScreenWidth(), getScreenHeight(), PartState::getAreaForOthers);
            CustomHudPart custom = this.custom;
            Matrix3x2f matrix = new Matrix3x2f(this.layout.matrix);
            // The content of own parts is where it got drawn, and not where the part is
            if (custom != null) custom.moveToPlace(matrix, this.getContentArea(), original);
            this.transform.set(matrix, this.layout.tint, this.layout.opacity);
            this.layoutVersion = version;
        } finally {
            this.layoutRunning = false;
        }
        return this.layout;
    }

    @Nullable
    private static GuiArea getAreaForOthers(@NotNull HudPart other) {
        if (!other.isVisible()) return null;
        PartLayout layout = other.state.getLayout();
        return (layout != null) ? layout.getArea() : null;
    }

    @NotNull
    GuiArea getOriginalAreaOrNothing() {
        GuiArea area = this.getOriginalArea();
        return (area != null) ? area : NOTHING;
    }

    /**
     * The area of a part that only groups other ones.
     */
    interface FixedArea {

        @Nullable
        GuiArea get(float screenWidth, float screenHeight, @Nullable GuiArea children);

    }

}
