package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Comparator;
import java.util.List;

/**
 * One thing in the HUD, like the hotbar or a minimap. Get one from {@link HudParts} or {@link VanillaHudParts}. This object is only for reading, except for {@link #change(Identifier)}.
 *
 * <p>There is only one object for every ID, so parts can get compared with {@code ==}.</p>
 *
 * <p>Everything about its place is from the last time the HUD got drawn. Screens get drawn after the HUD, so they see the current frame. Code that runs before the HUD sees the last one.</p>
 */
public final class HudPart {

    /** From the bottom to the top. */
    static final Comparator<HudPart> DRAW_ORDER = Comparator.comparingInt(part -> part.state.drawOrder);

    private final Identifier id;
    final PartState state;

    HudPart(@NotNull Identifier id) {
        this.id = id;
        this.state = new PartState(this);
    }

    /**
     * Returns the ID, which always starts with the ID of the mod that the part belongs to. It stays the same after a restart.
     */
    @NotNull
    public Identifier getId() {
        return this.id;
    }

    /**
     * Returns the mod that the part belongs to, or {@code minecraft}. If another mod replaced a part of Minecraft, this is still {@code minecraft}, see {@link #getDrawingModId()}.
     */
    @NotNull
    public String getModId() {
        return this.id.getNamespace();
    }

    /**
     * Returns the mod that really draws the part, for example the one that replaced the hearts of Minecraft. Normally the same as {@link #getModId()}.
     */
    @NotNull
    public String getDrawingModId() {
        String modId = this.state.drawingModId;
        return (modId != null) ? modId : this.getModId();
    }

    /**
     * Returns the name in the current language. Without a translation, it's a readable version of the ID. Get it again every time instead of keeping it, so it follows the language of the game.
     */
    @NotNull
    public String getDisplayName() {
        return PartNames.getDisplayName(this);
    }

    /**
     * How Persephone knows about this part. NULL if it doesn't exist.
     */
    @Nullable
    public Origin getOrigin() {
        return this.state.origin;
    }

    /**
     * True if there is something with this ID. Parts that Persephone had to find on its own exist as soon as they showed up once, also if that was in an earlier session, and until their mod gets
     * removed. Says nothing about if it's visible right now.
     */
    public boolean exists() {
        return this.state.origin != null;
    }

    /**
     * Returns the part this one belongs to. It gets moved, scaled, faded and hidden together with it, but can also get changed on its own. For example, the hotbar is the parent of the offhand slot, and
     * the hunger bar is the parent of what AppleSkin draws on top of it.
     *
     * @return NULL if it has none.
     */
    @Nullable
    public HudPart getParent() {
        return this.state.parent;
    }

    /**
     * Returns all parts that have this one as {@link #getParent()}. The list never changes, so get a new one to see changes.
     */
    @NotNull
    public List<HudPart> getChildren() {
        return this.state.children;
    }

    /**
     * True if the part covers the whole screen, like the vignette or the overlay of a pumpkin. Moving such a part makes no sense, but hiding and fading it does.
     */
    public boolean isFullscreen() {
        return this.state.isFullscreen();
    }

    /**
     * True if Minecraft or the mod wants to show the part right now. <b>It can still be hidden by a {@link HudChange}</b>, see {@link #isVisible()}.
     */
    public boolean isDrawn() {
        return this.state.isDrawn();
    }

    /**
     * True if a {@link HudChange} hides this part or its parent, no matter if there would be something to see. Mods can use it to skip work for their own parts.
     */
    public boolean isHidden() {
        return this.state.isHidden();
    }

    /**
     * True if the player can see the part right now, so it's drawn and not hidden. Parts behind something else count as visible.
     */
    public boolean isVisible() {
        return this.isDrawn() && !this.isHidden();
    }

    /**
     * Where the part is on the screen, with all changes. If it's rotated, this is the area without the rotation, which always goes around the center. Use {@link #contains(double, double)} to find out
     * if the mouse is over it.
     *
     * <p>Small movements don't change this, like hearts that shake. Parts without own content have the area around all of their children.</p>
     *
     * @return NULL if it isn't {@link #isDrawn() drawn}. Hidden parts that are still drawn have one.
     */
    @Nullable
    public GuiArea getBounds() {
        return this.isDrawn() ? this.getLastBounds() : null;
    }

    /**
     * Where the part would be without any changes.
     *
     * @return NULL if it isn't {@link #isDrawn() drawn}.
     */
    @Nullable
    public GuiArea getOriginalBounds() {
        return this.isDrawn() ? this.state.getOriginalArea() : null;
    }

    /**
     * Where the part was when it got drawn for the last time, with its current changes and for the current size of the window. Made for HUD editors, which also have to show things that are only there
     * sometimes, like boss bars. Also works after a restart, and is the same as {@link #getBounds()} while the part is drawn. Parts of Minecraft that never got drawn have the place where they usually are.
     *
     * @return NULL if it never got drawn.
     */
    @Nullable
    public GuiArea getLastBounds() {
        PartLayout layout = this.state.getLayout();
        return (layout != null) ? layout.getArea() : null;
    }

    /**
     * True if the point is in the {@link #getLastBounds()} of the part. Also works if it's rotated or tilted. Check {@link #isVisible()} too if the player has to see the part.
     */
    public boolean contains(double x, double y) {
        PartLayout layout = this.state.getLayout();
        return (layout != null) && layout.contains(x, y);
    }

    /**
     * Returns the change that your mod makes to this part, and creates it if there is none yet. A new one does nothing until something gets set:
     *
     * <pre>{@code
     * VanillaHudParts.BOSS_BARS.change(Identifier.fromNamespaceAndPath("mymod", "make_room")).moveBy(0, 20);
     * }</pre>
     *
     * <p>This always returns the same object for the same ID, so there is no need to keep it in a field.</p>
     *
     * @param changeId One ID for every feature that changes something, with your mod ID as namespace. The same one can be used for many parts.
     */
    @NotNull
    public HudChange change(@NotNull Identifier changeId) {
        return PartRegistry.getChange(changeId, this);
    }

    /**
     * Returns the changes of all mods for this part in the order they apply, also the ones that aren't active right now and the ones from {@link HudParts#changeAll}. The list never changes, so get a
     * new one to see changes.
     */
    @NotNull
    public List<HudChange> getChanges() {
        return this.state.changes;
    }

    /**
     * Draws something exactly onto the part, for example a frame in a HUD editor. The top left corner of the part is at 0, 0, and the result gets moved, scaled and rotated like the part. If the part isn't
     * there right now, this uses its {@link #getLastBounds()}. Does nothing if it never got drawn.
     *
     * <p>This only draws once, and above the HUD. Use {@link HudChange#drawBehind} or {@link HudChange#drawInFront} for something that should stay.</p>
     */
    public void drawOnto(@NotNull GuiGraphicsExtractor graphics, @NotNull HudChange.Painter painter) {
        PartLayout layout = this.state.getLayout();
        if (layout == null) return;
        GuiArea area = this.state.getOriginalAreaOrNothing();
        graphics.pose().pushMatrix();
        graphics.pose().mul(layout.matrix).translate(area.x(), area.y());
        painter.paint(graphics, area.width(), area.height());
        graphics.pose().popMatrix();
    }

    @Override
    @NotNull
    public String toString() {
        return "HudPart[" + this.id + "]";
    }

    /**
     * How Persephone knows about a part.
     */
    public enum Origin {

        /** It's from Minecraft, see {@link VanillaHudParts}. */
        VANILLA,
        /** A mod added it with {@link HudParts#add}. */
        ADDED,
        /** It's in the HUD file of a mod, see {@link HudParts}. */
        HUD_FILE,
        /** It's a HUD layer that a mod registered with Fabric API or NeoForge. If a mod draws everything in one layer, this is one big part, until the mod adds a HUD file. */
        HUD_LAYER,
        /** Persephone found it on its own. Most of the time, this is right. But two things that are close together can end up as one part, and the ID can change when the mod gets updated. */
        GUESSED

    }

}
