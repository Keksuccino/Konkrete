package de.keksuccino.persephone.hud;

import com.google.gson.annotations.JsonAdapter;
import de.keksuccino.persephone.math.Easing;
import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What a mod wants to be different about a {@link HudPart}. Get one with {@link HudPart#change(Identifier)}, or with {@link HudParts#changeAll} for many parts at once:
 *
 * <pre>{@code
 * HudChange change = VanillaHudParts.SCOREBOARD.change(Identifier.fromNamespaceAndPath("mymod", "small_scoreboard")).scale(0.75F).opacity(0.5F);
 * // Later, when it's not needed anymore
 * change.remove();
 *
 * // Slides the hotbar out of the screen after five seconds without using it, and back in
 * VanillaHudParts.HOTBAR_AREA.change(Identifier.fromNamespaceAndPath("mymod", "auto_hide")).moveBy(0, 60).activeWhen(() -> getIdleSeconds() > 5)
 *         .animate(Easing.OUT_CUBIC, 0.3F).priority(HudChange.EFFECT_PRIORITY);
 * }</pre>
 *
 * <p>Everything that doesn't get set stays as it is. Calling a method again replaces the last value, so {@code moveBy(5, 0)} two times still moves the part by 5.</p>
 *
 * <p><b>If more than one change affects a part, they get combined.</b> The ones with a lower {@link #priority(int)} apply first. With the same priority, the older one applies first.</p>
 * <ul>
 *     <li>{@link #moveBy} adds up, {@link #scale}, {@link #opacity} and {@link #tint} get multiplied, and {@link #rotate} and {@link #tilt} add up. So these never work against each other.</li>
 *     <li>{@link #moveTo} replaces the place that all changes before it came up with. Later ones still move the part away from there.</li>
 *     <li>For {@link #hide} and {@link #show}, the last one that says something about it wins. It's the same for the order and for {@link #drawInstead}.</li>
 *     <li>The changes of the parent come after all of them, and affect the part as if both were one picture.</li>
 * </ul>
 *
 * <p>Nothing gets changed in the part itself. So after a change got removed, the part is exactly where it would have been without it, also if its mod or another change moved it in the meantime.</p>
 *
 * <p>Changes stay until they get removed or the game closes. <b>They don't get saved.</b> Do that with {@link #getValues()}, and apply them again while the game starts. The part doesn't have to exist for
 * that.</p>
 */
public final class HudChange {

    /**
     * For everything that the player decided on his own, like in a HUD editor. It applies after the changes that mods make on their own, which have the priority 0, so the player has the last word.
     */
    public static final int USER_PRIORITY = 1000;
    /**
     * For effects that have to work no matter where the player placed the part, like sliding it out of the screen. With the default priority, a {@link #moveTo} of the player would replace the movement.
     */
    public static final int EFFECT_PRIORITY = 2000;

    private static final Logger LOGGER = LogManager.getLogger();

    private final Identifier id;
    @Nullable
    private volatile HudPart part;
    /** NULL if this only changes one part. */
    @Nullable
    private volatile Predicate<? super HudPart> filter;
    private volatile Values values = Values.NONE;
    @Nullable
    volatile Painter painterBehind;
    @Nullable
    volatile Painter painterInFront;
    @Nullable
    volatile Painter painterInstead;
    @Nullable
    private volatile BooleanSupplier rule;
    private volatile int priority;
    @Nullable
    private volatile Easing easing;
    private volatile float seconds;
    @Nullable
    private volatile Consumer<? super HudChange> frameAction;
    private volatile boolean removed;

    // Only the main thread uses these
    /** What the running animation started with. */
    private Values animationStart = Values.NONE;
    private Values animationTarget = Values.NONE;
    /** How much of the time of the animation is over, from 0 to 1. */
    private float animationTime = 1.0F;
    private float activeTime;
    private boolean wasOn;
    private boolean wasMoving;
    private boolean ruleFailed;
    private boolean actionFailed;
    private boolean painterFailed;
    @Nullable
    private ActiveChange active;

    HudChange(@NotNull Identifier id, @Nullable HudPart part, @Nullable Predicate<? super HudPart> filter) {
        this.id = id;
        this.part = part;
        this.filter = filter;
    }

    @NotNull
    public Identifier getId() {
        return this.id;
    }

    /**
     * @return The part this changes, or NULL if it's a change from {@link HudParts#changeAll}.
     */
    @Nullable
    public HudPart getPart() {
        return this.part;
    }

    // ---------------------------------------- Place ----------------------------------------

    /**
     * Moves the part away from where it would be. It still follows when its mod or another change moves it.
     *
     * @param x To the right, or to the left if it's negative.
     * @param y Down, or up if it's negative.
     * @return This change.
     */
    @NotNull
    public HudChange moveBy(float x, float y) {
        return this.edit(values -> {
            values.offsetX = x;
            values.offsetY = y;
        });
    }

    /**
     * Places the part on the screen, no matter where its mod wants it.
     *
     * @param anchor This point of the part goes to the same point of the screen. So with {@link GuiAnchor#BOTTOM_RIGHT}, a part that gets wider grows to the left.
     * @param x How far to the right from there, or to the left if it's negative.
     * @param y How far down from there, or up if it's negative.
     * @return This change.
     */
    @NotNull
    public HudChange moveTo(@NotNull GuiAnchor anchor, float x, float y) {
        return this.setPlace(new Place(null, anchor, anchor, x, y));
    }

    /**
     * Places the top left corner of the part at a point of the screen, for example where the player dropped it in a HUD editor. Finds the best anchor for it on its own, so the part is also at the right
     * place if the window has another size later.
     *
     * <p>This needs the size of the part. If it never got drawn until now, the anchor is {@link GuiAnchor#TOP_LEFT}.</p>
     *
     * @return This change.
     */
    @NotNull
    public HudChange moveTo(float x, float y) {
        GuiArea area = (this.part != null) ? this.part.getLastBounds() : null;
        if (area == null) return this.moveTo(GuiAnchor.TOP_LEFT, x, y);
        float screenWidth = PartState.getScreenWidth();
        float screenHeight = PartState.getScreenHeight();
        GuiAnchor anchor = GuiAnchor.closestTo(new GuiArea(x, y, area.width(), area.height()), screenWidth, screenHeight);
        return this.moveTo(anchor, x - ((screenWidth - area.width()) * anchor.horizontal()), y - ((screenHeight - area.height()) * anchor.vertical()));
    }

    /**
     * Places the part next to another one and follows it. <b>While the other part isn't visible, this does nothing</b>, so the part is where it would be without it.
     *
     * <pre>{@code
     * // Shows the compass centered below the minimap, with a gap of 4
     * compass.moveTo(minimap, GuiAnchor.BOTTOM, GuiAnchor.TOP, 0, 4);
     * }</pre>
     *
     * @param other Must not be placed next to this part, or both don't get moved.
     * @param otherPoint The point of the other part that this one goes to.
     * @param ownPoint The point of this part that goes there.
     * @return This change.
     */
    @NotNull
    public HudChange moveTo(@NotNull HudPart other, @NotNull GuiAnchor otherPoint, @NotNull GuiAnchor ownPoint, float x, float y) {
        return this.setPlace(new Place(other, otherPoint, ownPoint, x, y));
    }

    /**
     * Moves the part back into the screen if it's outside of it after this change, for example because the window is smaller now. Changes that come later can still move it out. Parts that are bigger than
     * the screen stay where they are.
     *
     * @return This change.
     */
    @NotNull
    public HudChange keepOnScreen() {
        return this.edit(values -> values.keepOnScreen = true);
    }

    // ---------------------------------------- Look ----------------------------------------

    /**
     * Makes the part bigger or smaller. It grows away from the edge of the screen it's at, so a bigger hotbar doesn't leave the screen. Use {@link #pivot} to change that.
     *
     * @param factor 2 for the double size.
     * @return This change.
     */
    @NotNull
    public HudChange scale(float factor) {
        return this.scale(factor, factor);
    }

    /**
     * Stretches the part. To get a certain size, divide it by the one of {@link HudPart#getOriginalBounds()}, but remember that many parts change their size all the time.
     *
     * @return This change.
     */
    @NotNull
    public HudChange scale(float horizontal, float vertical) {
        return this.edit(values -> {
            values.scaleX = horizontal;
            values.scaleY = vertical;
        });
    }

    /**
     * Sets the point of the part that stays where it is while it gets scaled.
     *
     * @param pivot NULL to use the anchor of {@link #moveTo}, or the best one for the place of the part, which is the default.
     * @return This change.
     */
    @NotNull
    public HudChange pivot(@Nullable GuiAnchor pivot) {
        return this.edit(values -> values.pivot = pivot);
    }

    /**
     * Rotates the part around its center.
     *
     * @param degrees Clockwise.
     * @return This change.
     */
    @NotNull
    public HudChange rotate(float degrees) {
        return this.edit(values -> values.rotation = degrees);
    }

    /**
     * Tilts the part around its center, see {@link de.keksuccino.persephone.rendering.transform.PoseUtils#rotateAndTilt}.
     *
     * @param vertical In degrees, around the X axis.
     * @param horizontal In degrees, around the Y axis.
     * @return This change.
     */
    @NotNull
    public HudChange tilt(float vertical, float horizontal) {
        return this.edit(values -> {
            values.verticalTilt = vertical;
            values.horizontalTilt = horizontal;
        });
    }

    /**
     * Makes the part transparent.
     *
     * @param opacity From 0 to 1. With 0, it's invisible, but still counts as visible. Use {@link #hide()} to really hide it.
     * @return This change.
     */
    @NotNull
    public HudChange opacity(float opacity) {
        return this.edit(values -> values.opacity = Math.clamp(opacity, 0.0F, 1.0F));
    }

    /**
     * Multiplies all colors of the part with this one. So white changes nothing, and black turns everything black.
     *
     * @param rgb Use {@link #opacity} for the alpha channel, which gets ignored here.
     * @return This change.
     */
    @NotNull
    public HudChange tint(int rgb) {
        return this.edit(values -> values.tint = rgb & 0xFFFFFF);
    }

    /**
     * Hides the part and all of its children. The mod that draws it doesn't notice that, so things like cooldowns go on.
     *
     * @return This change.
     */
    @NotNull
    public HudChange hide() {
        return this.setVisible(false);
    }

    /**
     * Shows the part, even if a change with a lower priority hides it. <b>This isn't the opposite of {@link #hide()}</b>, which is {@link #remove()} or {@link #activeWhen}. It also can't show something
     * that Minecraft or the mod doesn't draw right now. Only use it if the player explicitly wants that.
     *
     * @return This change.
     */
    @NotNull
    public HudChange show() {
        return this.setVisible(true);
    }

    // ---------------------------------------- Order ----------------------------------------

    /**
     * Draws the part right above another one.
     *
     * @return This change.
     */
    @NotNull
    public HudChange above(@NotNull HudPart other) {
        return this.setOrder(new Order(Objects.requireNonNull(other), true));
    }

    /**
     * Draws the part right below another one.
     *
     * @return This change.
     */
    @NotNull
    public HudChange below(@NotNull HudPart other) {
        return this.setOrder(new Order(Objects.requireNonNull(other), false));
    }

    /**
     * Draws the part above the whole HUD, but still below screens.
     *
     * @return This change.
     */
    @NotNull
    public HudChange onTop() {
        return this.setOrder(new Order(null, true));
    }

    /**
     * Draws the part below the whole HUD.
     *
     * @return This change.
     */
    @NotNull
    public HudChange atBottom() {
        return this.setOrder(new Order(null, false));
    }

    // ---------------------------------------- Own content ----------------------------------------

    /**
     * Draws something behind the part while it's visible, like a background. It gets moved, scaled and faded together with the part.
     *
     * @param painter NULL to remove it again. Every change has only one.
     * @return This change.
     */
    @NotNull
    public HudChange drawBehind(@Nullable Painter painter) {
        this.painterBehind = painter;
        return this.changed();
    }

    /**
     * Draws something on top of the part while it's visible. Everything else is the same as for {@link #drawBehind}.
     *
     * @return This change.
     */
    @NotNull
    public HudChange drawInFront(@Nullable Painter painter) {
        this.painterInFront = painter;
        return this.changed();
    }

    /**
     * Draws something instead of the part, whenever and wherever the part would be visible. So the part keeps its ID, its place and the changes of all other mods, and only looks different.
     *
     * @return This change.
     */
    @NotNull
    public HudChange drawInstead(@Nullable Painter painter) {
        this.painterInstead = painter;
        return this.changed();
    }

    // ---------------------------------------- When and how it applies ----------------------------------------

    /**
     * Only applies this change while the rule is TRUE. Replaces the last rule.
     *
     * @param rule Gets asked once per frame, so it has to be fast. NULL to always apply it, which is the default.
     * @return This change.
     */
    @NotNull
    public HudChange activeWhen(@Nullable BooleanSupplier rule) {
        this.rule = rule;
        return this.changed();
    }

    /**
     * Sets when this change applies compared to other ones, see {@link HudChange}. The default is 0. Everything that the player decided needs {@link #USER_PRIORITY}, and effects that move
     * the part need {@link #EFFECT_PRIORITY}.
     *
     * @return This change.
     */
    @NotNull
    public HudChange priority(int priority) {
        this.priority = priority;
        if (!this.removed) PartRegistry.onPriorityChange(this);
        return this.changed();
    }

    /**
     * From now on, everything that gets set moves there smoothly. This includes {@link #activeWhen}, {@link #reset()}, and {@link #hide()}, which fades the part out. The order and own content still change
     * right away, and so does {@link #remove()}.
     *
     * @param easing NULL to turn the animation off, which is the default.
     * @return This change.
     */
    @NotNull
    public HudChange animate(@Nullable Easing easing, float seconds) {
        this.easing = easing;
        this.seconds = Math.max(0.0F, seconds);
        return this;
    }

    /**
     * Runs an action right before the HUD gets drawn, as long as this change exists. Made for own animations:
     *
     * <pre>{@code
     * change.everyFrame(c -> c.rotate((float)Math.sin(Util.getMillis() / 200.0D) * 5.0F));
     * }</pre>
     *
     * @param action Has to be fast. NULL to stop it.
     * @return This change.
     */
    @NotNull
    public HudChange everyFrame(@Nullable Consumer<? super HudChange> action) {
        this.frameAction = action;
        return this;
    }

    /**
     * True if the change affects the part right now, so it isn't removed and its rule is TRUE.
     */
    public boolean isActive() {
        return !this.removed && this.testRule();
    }

    // ---------------------------------------- Saving and removing ----------------------------------------

    /**
     * Returns everything about the place, the look and the order as one object that never changes. Good for saving it, and for undoing something in a HUD editor.
     */
    @NotNull
    public Values getValues() {
        return this.values;
    }

    /**
     * Replaces everything about the place, the look and the order. Own content, the rule, the priority and the animation stay.
     *
     * @return This change.
     */
    @NotNull
    public HudChange setValues(@NotNull Values values) {
        if (this.values.equals(values)) return this;
        this.values = values;
        return this.changed();
    }

    /**
     * Same as {@link #setValues} with {@link Values#NONE}, so this change does nothing until something gets set again.
     *
     * @return This change.
     */
    @NotNull
    public HudChange reset() {
        return this.setValues(Values.NONE);
    }

    /**
     * Removes this change, and the part looks like it never existed. A removed change can't come back. {@link HudPart#change(Identifier)} creates a new one then. Does nothing if it's already removed.
     */
    public void remove() {
        if (this.removed) return;
        this.removed = true;
        PartRegistry.remove(this);
    }

    // ---------------------------------------- Internal ----------------------------------------

    @NotNull
    private HudChange edit(@NotNull Consumer<HudValuesBuilder> edit) {
        HudValuesBuilder builder = new HudValuesBuilder(this.values);
        edit.accept(builder);
        return this.setValues(builder.build());
    }

    @NotNull
    private HudChange setPlace(@NotNull Place place) {
        return this.edit(values -> values.place = place);
    }

    @NotNull
    private HudChange setVisible(boolean visible) {
        return this.edit(values -> values.visible = visible);
    }

    @NotNull
    private HudChange setOrder(@NotNull Order order) {
        return this.edit(values -> values.order = order);
    }

    @NotNull
    private HudChange changed() {
        if (!this.removed) PartRegistry.onChange(this);
        return this;
    }

    int getPriority() {
        return this.priority;
    }

    void setFilter(@NotNull Predicate<? super HudPart> filter) {
        this.filter = filter;
    }

    /**
     * Gets called if the part has another ID now.
     */
    void setPart(@NotNull HudPart part) {
        this.part = part;
    }

    /**
     * True if this changes the part. For filters, this asks the filter.
     */
    boolean appliesTo(@NotNull HudPart part) {
        Predicate<? super HudPart> filter = this.filter;
        return (filter != null) ? filter.test(part) : (part == this.part);
    }

    private boolean testRule() {
        BooleanSupplier rule = this.rule;
        if (rule == null) return true;
        try {
            return rule.getAsBoolean();
        } catch (Exception ex) {
            if (!this.ruleFailed) LOGGER.error("[PERSEPHONE] The rule of the HUD change {} failed, so it counts as FALSE!", this.id, ex);
            this.ruleFailed = true;
            return false;
        }
    }

    /**
     * Moves the animation on. Runs once at the start of every frame, before {@link #getActive()} gets used.
     *
     * @param passedSeconds since the last frame
     */
    void update(float passedSeconds) {
        Consumer<? super HudChange> action = this.frameAction;
        if (action != null) {
            try {
                action.accept(this);
            } catch (Exception ex) {
                if (!this.actionFailed) LOGGER.error("[PERSEPHONE] The action of the HUD change {} failed!", this.id, ex);
                this.actionFailed = true;
            }
        }
        boolean on = this.testRule();
        Values target = this.values;
        Easing easing = this.easing;
        float step = ((easing != null) && (this.seconds > 0.0F)) ? passedSeconds / this.seconds : 1.0F;
        if (this.activeTime <= 0.0F) {
            // Nobody sees the change yet, so only its weight has to move
            this.animationStart = target;
            this.animationTarget = target;
            this.animationTime = 1.0F;
        } else if (!target.equals(this.animationTarget)) {
            this.animationStart = (easing != null) ? this.animationStart.mix(this.animationTarget, easing.ease(this.animationTime)) : target;
            this.animationTarget = target;
            this.animationTime = 0.0F;
        }
        this.animationTime = Math.min(1.0F, this.animationTime + step);
        this.activeTime = Math.clamp(this.activeTime + (on ? step : -step), 0.0F, 1.0F);
        boolean moving = (this.animationTime < 1.0F) || ((this.activeTime > 0.0F) && (this.activeTime < 1.0F));
        if ((on != this.wasOn) || (this.wasMoving && !moving)) this.changed();
        this.wasOn = on;
        this.wasMoving = moving;
        if ((this.activeTime <= 0.0F) || (target.equals(Values.NONE) && (this.animationTime >= 1.0F))) {
            this.active = null;
            return;
        }
        float progress = (easing != null) ? easing.ease(this.animationTime) : this.animationTime;
        float weight = (easing != null) ? easing.ease(this.activeTime) : this.activeTime;
        this.active = new ActiveChange((progress == 1.0F) ? target : this.animationStart, target, progress, weight);
    }

    /**
     * What this changes in the current frame, or NULL if nothing.
     */
    @Nullable
    ActiveChange getActive() {
        return this.active;
    }

    void onPainterFailure(@NotNull Exception ex) {
        if (!this.painterFailed) LOGGER.error("[PERSEPHONE] The HUD change {} failed to draw something!", this.id, ex);
        this.painterFailed = true;
    }

    /**
     * True if own content gets drawn in the current frame.
     */
    boolean hasActivePainters() {
        return (this.activeTime > 0.0F) && ((this.painterBehind != null) || (this.painterInFront != null) || (this.painterInstead != null));
    }

    /**
     * Draws something onto a part.
     */
    @FunctionalInterface
    public interface Painter {

        /**
         * @param graphics The top left corner of the part is at 0, 0.
         * @param width The size of the part without any scale, because that already is in the pose.
         */
        void paint(@NotNull GuiGraphicsExtractor graphics, float width, float height);

    }

    /**
     * Everything about the place, the look and the order of a {@link HudChange}. Every Gson can store it, so it also works in a {@link de.keksuccino.persephone.config.options.ModOptions} class:
     *
     * <pre>{@code
     * public final Option<Map<String, HudChange.Values>> layout = this.hud.option("layout", new TypeToken<Map<String, HudChange.Values>>() {}.getType(), Map.of());
     * }</pre>
     *
     * <p>The JSON only contains what is different from {@link #NONE}, so {@code {"offset_x": 12.0}} is a complete one. Parts get stored with their ID.</p>
     *
     * @param place NULL if the part stays where it is and only gets moved by the offset.
     * @param tint An RGB color, white if there is none.
     * @param visible TRUE for {@link HudChange#show()}, FALSE for {@link HudChange#hide()}, or NULL if this says nothing about it.
     * @param pivot NULL for the automatic one.
     * @param order NULL if the order stays.
     */
    @JsonAdapter(HudValuesAdapter.class)
    public record Values(@Nullable Place place, float offsetX, float offsetY, float scaleX, float scaleY, float rotation, float verticalTilt, float horizontalTilt, float opacity, int tint, @Nullable Boolean visible, @Nullable GuiAnchor pivot, boolean keepOnScreen, @Nullable Order order) {

        /** Changes nothing. */
        public static final Values NONE = new Values(null, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0xFFFFFF, null, null, false, null);

        /**
         * Returns the state between this one and another one. Everything that isn't a number switches in the middle.
         */
        @NotNull
        Values mix(@NotNull Values other, float progress) {
            if (progress >= 1.0F) return other;
            if (progress <= 0.0F) return this;
            Values closer = (progress < 0.5F) ? this : other;
            return new Values(closer.place, mix(this.offsetX, other.offsetX, progress), mix(this.offsetY, other.offsetY, progress), mix(this.scaleX, other.scaleX, progress), mix(this.scaleY, other.scaleY, progress), mix(this.rotation, other.rotation, progress), mix(this.verticalTilt, other.verticalTilt, progress), mix(this.horizontalTilt, other.horizontalTilt, progress), mix(this.opacity, other.opacity, progress), ARGB.srgbLerp(progress, this.tint, other.tint) & 0xFFFFFF, closer.visible, closer.pivot, closer.keepOnScreen, closer.order);
        }

        private static float mix(float from, float to, float progress) {
            return ActiveChange.lerp(progress, from, to);
        }

    }

    /**
     * Where a part gets placed, see {@link HudChange#moveTo}.
     *
     * @param other The part it's next to, or NULL for the screen.
     */
    public record Place(@Nullable HudPart other, @NotNull GuiAnchor otherPoint, @NotNull GuiAnchor ownPoint, float x, float y) {
    }

    /**
     * Where a part is in the order of the HUD.
     *
     * @param other NULL for the whole HUD.
     */
    public record Order(@Nullable HudPart other, boolean above) {
    }

}
