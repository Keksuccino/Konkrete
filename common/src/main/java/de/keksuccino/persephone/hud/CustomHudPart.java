package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.trace.TraceScope;
import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * A part that a mod added to the HUD with {@link HudParts#add(Identifier, Renderable)}:
 *
 * <pre>{@code
 * private static final CustomHudPart COINS = HudParts.add(Identifier.fromNamespaceAndPath("mymod", "coins"), CoinHud::draw)
 *         .at(GuiAnchor.BOTTOM_RIGHT, -5, -5)
 *         .visibleWhen(() -> CoinHud.getCoins() > 0);
 *
 * // The size gets measured, so this is the whole code for a text that stays in the corner, no matter how long it is
 * private static void draw(GuiGraphicsExtractor graphics) {
 *     graphics.text(Minecraft.getInstance().font, getCoins() + " coins", 0, 0, -1);
 * }
 * }</pre>
 *
 * <p>Its name comes from the translation key {@code hud_part.<mod ID>.<path of the ID>}, like {@code hud_part.mymod.coins}. Slashes in the ID become dots.</p>
 *
 * <p>This is the side of the mod that adds the part. Everything that other mods see is in {@link #getPart()}. If the player moves or hides the part, your code doesn't notice, and doesn't have to. Only
 * if drawing it takes a lot of work, ask {@link HudPart#isHidden()} before doing that.</p>
 *
 * <p>If the part fails while it gets drawn, the game crashes, like it does for screens, and the crash report contains the ID of the part. If a rule fails, it counts as FALSE, and only the first failure
 * gets logged.</p>
 */
public final class CustomHudPart {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final GuiArea EMPTY = new GuiArea(0.0F, 0.0F, 0.0F, 0.0F);

    private static final List<CustomHudPart> ALL = new CopyOnWriteArrayList<>();

    private final HudPart part;
    private final Renderable renderable;
    private final TraceScope scope;
    @Nullable
    private volatile HudChange.Place place;
    @Nullable
    private volatile BooleanSupplier rule;
    /** NULL to measure it. */
    @Nullable
    private volatile GuiArea fixedArea;
    @Nullable
    private volatile HudChange.Order order;
    private volatile boolean removed;
    private boolean ruleFailed;

    private CustomHudPart(@NotNull Identifier id, @NotNull Renderable renderable) {
        this.part = PartRegistry.create(id, HudPart.Origin.ADDED, null);
        this.renderable = renderable;
        this.scope = new TraceScope(this, id.getNamespace(), id.getPath());
    }

    @NotNull
    static synchronized CustomHudPart create(@NotNull Identifier id, @NotNull Renderable renderable) {
        if (PartRegistry.get(id).state.custom != null) throw new IllegalArgumentException("[PERSEPHONE] There already is a HUD part with the ID " + id + "!");
        CustomHudPart part = new CustomHudPart(id, Objects.requireNonNull(renderable));
        part.part.state.custom = part;
        ALL.add(part);
        return part;
    }

    /**
     * What all mods see of this part. Also needed to change it, for example to show it below the minimap of another mod, see {@link HudChange#moveTo(HudPart, GuiAnchor, GuiAnchor, float, float)}.
     */
    @NotNull
    public HudPart getPart() {
        return this.part;
    }

    /**
     * Places the part on the screen, no matter where the renderable draws. Without this, it stays where it got drawn. This is only the normal place, so the player and other mods can still move it.
     *
     * @param anchor This point of the part goes to the same point of the screen. So with {@link GuiAnchor#BOTTOM_RIGHT}, a part that gets wider grows to the left.
     * @param x How far to the right from there. Negative numbers go to the left, so that's what everything at the right edge needs.
     * @param y How far down from there. Negative numbers go up.
     * @return This part.
     */
    @NotNull
    public CustomHudPart at(@NotNull GuiAnchor anchor, float x, float y) {
        this.place = new HudChange.Place(null, anchor, anchor, x, y);
        return this;
    }

    /**
     * Only draws the part while the rule is TRUE. Replaces the last rule. The part is always invisible while the whole HUD is hidden, for example with F1, so the rule doesn't have to check that.
     *
     * @param rule Gets asked in every frame, so it has to be fast. NULL to always draw the part, which is the default.
     * @return This part.
     */
    @NotNull
    public CustomHudPart visibleWhen(@Nullable BooleanSupplier rule) {
        this.rule = rule;
        return this;
    }

    /**
     * Sets a fixed size instead of measuring what got drawn. Only needed if the content changes its size all the time and should not move because of that. The content starts at 0, 0 then, and can also be
     * bigger.
     *
     * @return This part.
     */
    @NotNull
    public CustomHudPart size(float width, float height) {
        this.fixedArea = new GuiArea(0.0F, 0.0F, width, height);
        return this;
    }

    /**
     * Draws the part right above another one instead of right below the chat.
     *
     * @return This part.
     */
    @NotNull
    public CustomHudPart above(@NotNull HudPart other) {
        this.order = new HudChange.Order(Objects.requireNonNull(other), true);
        return this;
    }

    /**
     * Draws the part right below another one instead of right below the chat.
     *
     * @return This part.
     */
    @NotNull
    public CustomHudPart below(@NotNull HudPart other) {
        this.order = new HudChange.Order(Objects.requireNonNull(other), false);
        return this;
    }

    /**
     * Makes this part belong to another one, so both get moved, scaled and hidden together. Made for things that get drawn onto something else, like numbers on the hotbar. See {@link HudPart#getParent()}.
     *
     * @return This part.
     */
    @NotNull
    public CustomHudPart parent(@Nullable HudPart parent) {
        PartRegistry.setParent(this.part, parent);
        return this;
    }

    /**
     * For parts that had another ID in older versions of the mod. Everything that players and other mods saved for the old ID also counts for this part. Call it once for every old ID.
     *
     * @return This part.
     */
    @NotNull
    public CustomHudPart renamedFrom(@NotNull Identifier oldId) {
        PartRegistry.rename(oldId, this.part.getId());
        return this;
    }

    /**
     * Removes the part from the HUD. Changes for it stay, and apply again if something adds a part with the same ID. Does nothing if it's already removed. To only hide it, use {@link #visibleWhen}.
     */
    public void remove() {
        if (this.removed) return;
        this.removed = true;
        ALL.remove(this);
        this.part.state.custom = null;
        PartRegistry.remove(this.part);
    }

    // ---------------------------------------- Internal ----------------------------------------

    /**
     * Draws all parts that mods added and that should be visible.
     */
    static void drawAll(@NotNull GuiGraphicsExtractor graphics) {
        for (CustomHudPart part : ALL) if (part.testRule()) part.draw(graphics);
    }

    private void draw(@NotNull GuiGraphicsExtractor graphics) {
        TraceNode before = HudTrace.enterScope(this.scope);
        graphics.pose().pushMatrix();
        try {
            this.renderable.extractRenderState(graphics);
        } catch (Throwable ex) {
            CrashReport report = CrashReport.forThrowable(ex, "Drawing a part of the HUD");
            report.addCategory("HUD part").setDetail("ID", this.part.getId());
            throw new ReportedException(report);
        } finally {
            graphics.pose().popMatrix();
            HudTrace.exit(before);
        }
    }

    private boolean testRule() {
        BooleanSupplier rule = this.rule;
        if (rule == null) return true;
        try {
            return rule.getAsBoolean();
        } catch (Exception ex) {
            if (!this.ruleFailed) LOGGER.error("[PERSEPHONE] The rule of the HUD part {} failed, so it stays invisible!", this.part.getId(), ex);
            this.ruleFailed = true;
            return false;
        }
    }

    /**
     * True if the part isn't at the place where it got drawn, or not at its normal place in the order.
     */
    boolean needsOwnLayers() {
        return (this.place != null) || (this.order != null);
    }

    @Nullable
    HudChange.Order getOrder() {
        return this.order;
    }

    /**
     * Returns where the part is without the changes of other mods.
     *
     * @param content where it got drawn, or NULL if it never was
     */
    @Nullable
    GuiArea getPlacedArea(@Nullable GuiArea content) {
        GuiArea area = (this.fixedArea != null) ? this.fixedArea : content;
        HudChange.Place place = this.place;
        if ((area == null) || (place == null)) return area;
        float x = ((PartState.getScreenWidth() - area.width()) * place.ownPoint().horizontal()) + place.x();
        float y = ((PartState.getScreenHeight() - area.height()) * place.ownPoint().vertical()) + place.y();
        return new GuiArea(x, y, area.width(), area.height());
    }

    /**
     * Makes the matrix also move the content from where it got drawn to where the part is.
     *
     * @param placed what {@link #getPlacedArea} returned
     */
    void moveToPlace(@NotNull Matrix3x2f matrix, @Nullable GuiArea content, @NotNull GuiArea placed) {
        GuiArea area = (this.fixedArea != null) ? this.fixedArea : ((content != null) ? content : EMPTY);
        matrix.translate(placed.x() - area.x(), placed.y() - area.y());
    }

}
