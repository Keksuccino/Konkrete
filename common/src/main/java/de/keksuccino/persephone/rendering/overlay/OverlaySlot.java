package de.keksuccino.persephone.rendering.overlay;

import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * A place for one overlay, see {@link ScreenOverlays}. The place always stays the same, no matter if it's empty or which overlay is in it. So something that comes and goes, like a window, should keep its
 * slot and only change the overlay in there. Slots can't switch places, so windows that come to the front when the user clicks them need one overlay together that sorts them.
 */
public final class OverlaySlot {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Predicate<Screen> ALWAYS = screen -> true;

    private final Identifier id;
    private final boolean permanent;
    /** NULL before the slot got added and after it got removed. */
    @Nullable
    private volatile OverlayStack stack;
    @Nullable
    private volatile Renderable overlay;
    private volatile Predicate<? super Screen> visibilityRule = ALWAYS;
    private volatile Predicate<? super Screen> inputRule = ALWAYS;
    /** Changes every time an overlay leaves this slot. This way, the input can find out if an overlay is still the same without keeping it in memory. */
    private int revision;
    private boolean failed;

    /**
     * @param permanent If nobody can remove this slot.
     */
    OverlaySlot(@NotNull Identifier id, boolean permanent) {
        this.id = Objects.requireNonNull(id);
        this.permanent = permanent;
    }

    @NotNull
    public Identifier getId() {
        return this.id;
    }

    /**
     * Shows the overlay in this slot instead of the current one. The rules of the slot stay. The old overlay loses its focus and gets no more calls, so it can get used again later. After the slot got
     * removed, this shows nothing.
     *
     * @param overlay NULL to leave the slot empty.
     * @return This slot.
     */
    @NotNull
    public OverlaySlot setOverlay(@Nullable Renderable overlay) {
        Renderable previous = this.overlay;
        if (previous == overlay) return this;
        this.revision++;
        this.failed = false;
        this.overlay = overlay;
        if (previous instanceof GuiEventListener listener) this.releaseFocus(listener);
        return this;
    }

    @Nullable
    public Renderable getOverlay() {
        return this.overlay;
    }

    /**
     * Only shows the overlay on some screens. Invisible overlays also get no input, but they still tick. Replaces the last rule.
     *
     * @param rule Gets asked multiple times per frame, so it has to be fast. NULL to show the overlay on all screens, which is the default.
     * @return This slot.
     */
    @NotNull
    public OverlaySlot visibleWhen(@Nullable Predicate<? super Screen> rule) {
        this.visibilityRule = (rule != null) ? rule : ALWAYS;
        return this;
    }

    /**
     * Only gives the overlay input on some screens or in some situations. While it gets none, it's still visible, but clicks go right through it. Presses it already used before still get finished.
     * Replaces the last rule.
     *
     * @param rule Gets asked for every input and multiple times per frame, so it has to be fast. Only while the overlay is visible. NULL to always give it input, which is the default.
     * @return This slot.
     */
    @NotNull
    public OverlaySlot inputWhen(@Nullable Predicate<? super Screen> rule) {
        this.inputRule = (rule != null) ? rule : ALWAYS;
        return this;
    }

    /**
     * True if there is an overlay in this slot that the user can see right now.
     */
    public boolean isVisible() {
        OverlayStack stack = this.stack;
        Screen screen = (stack != null) ? stack.getScreen() : null;
        return (screen != null) && this.isVisibleOn(screen);
    }

    /**
     * Removes the slot with its overlay, so its place is gone. A removed slot can't come back, but its ID is free again for a new one. Does nothing if it's already removed. To only hide the overlay, use
     * {@link #setOverlay(Renderable)} or {@link #visibleWhen(Predicate)}.
     *
     * @throws UnsupportedOperationException If it's one of the {@link ReservedOverlaySlots}, which always stay.
     */
    public void remove() {
        if (this.permanent) throw new UnsupportedOperationException("[PERSEPHONE] The overlay slot '" + this.id + "' can't get removed, only its overlay!");
        OverlayStack stack = this.stack;
        if (stack != null) stack.remove(this);
    }

    /**
     * Gets called by the stack when it adds or removes this slot.
     */
    void setStack(@Nullable OverlayStack stack) {
        this.stack = stack;
        if (stack == null) this.setOverlay(null);
    }

    boolean isVisibleOn(@NotNull Screen screen) {
        return (this.stack != null) && (this.overlay != null) && this.testRule(this.visibilityRule, screen);
    }

    private boolean testRule(@NotNull Predicate<? super Screen> rule, @NotNull Screen screen) {
        try {
            return rule.test(screen);
        } catch (Exception | LinkageError ex) {
            this.logFailure(ex);
            return false;
        }
    }

    /**
     * Returns the overlay if it can get input right now.
     */
    @Nullable
    private GuiEventListener getListener(@NotNull Screen screen) {
        // Most slots are empty, so the rules come last
        return ((this.overlay instanceof GuiEventListener listener) && this.isVisibleOn(screen) && this.testRule(this.inputRule, screen)) ? listener : null;
    }

    int getRevision() {
        return this.revision;
    }

    /**
     * Offers an input to the overlay if it can get input right now.
     *
     * @return If it used the input.
     */
    boolean offerInput(@NotNull Screen screen, @NotNull Predicate<GuiEventListener> input) {
        GuiEventListener listener = this.getListener(screen);
        return (listener != null) && this.callListener(listener, input);
    }

    /**
     * Gives an input to the overlay, no matter if it's visible.
     */
    void forceInput(@NotNull Predicate<GuiEventListener> input) {
        if (this.overlay instanceof GuiEventListener listener) this.callListener(listener, input);
    }

    private boolean callListener(@NotNull GuiEventListener listener, @NotNull Predicate<GuiEventListener> input) {
        try {
            return input.test(listener);
        } catch (Exception | LinkageError ex) {
            this.logFailure(ex);
            return false;
        } finally {
            // Containers give a widget the focus after it got clicked, also if the click removed the container from this slot. Its close button would still have the focus when it comes back.
            if (this.overlay != listener) this.releaseFocus(listener);
        }
    }

    void tick() {
        try {
            if (this.overlay instanceof TickableOverlay tickable) tickable.tick();
        } catch (Exception | LinkageError ex) {
            this.logFailure(ex);
        }
    }

    boolean isFocused() {
        return (this.overlay instanceof GuiEventListener listener) && listener.isFocused();
    }

    void releaseFocus() {
        if (this.overlay instanceof GuiEventListener listener) this.releaseFocus(listener);
    }

    private void releaseFocus(@NotNull GuiEventListener listener) {
        try {
            if (listener.isFocused()) listener.setFocused(false);
        } catch (Exception | LinkageError ex) {
            this.logFailure(ex);
        }
    }

    /**
     * A broken overlay must not stop the other ones. Only its first failure gets logged, because it can fail in every tick.
     */
    private void logFailure(@NotNull Throwable ex) {
        if (!this.failed) LOGGER.error("[PERSEPHONE] The screen overlay '{}' failed!", this.id, ex);
        this.failed = true;
    }

    @Override
    @NotNull
    public String toString() {
        return "OverlaySlot[" + this.id + "]";
    }

}
