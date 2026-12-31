package de.keksuccino.persephone.rendering.overlay;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Passes input to the overlays, from the top one to the bottom one, until one of them uses it. All methods return TRUE if the input must not reach the screen and the game anymore.
 *
 * <p>The start and the end of a press always go to the same place. If an overlay used the press of a key or mouse button, the release never reaches the game, and the other way around. Otherwise, things
 * would stay pressed forever, for example a slider of the screen.</p>
 */
final class OverlayInput {

    /** Same as in vanilla's {@code MouseHandler}. */
    private static final long DOUBLE_CLICK_MILLIS = 250L;

    private final OverlayStack stack;
    private final Predicate<InputConstants.Key> gameShortcuts;
    private final IntPredicate heldButtons;
    private final LongSupplier clock;
    /** The held mouse buttons whose press got used by an overlay. */
    private final Int2ObjectMap<Press> presses = new Int2ObjectOpenHashMap<>();
    /** The held mouse buttons whose press went to the screen. */
    private final IntSet screenButtons = new IntOpenHashSet();
    /**
     * The slots that only still have the focus because the user drags something in them, even though another screen opened. Containers of vanilla only pass drags on to the widget that has the focus, so
     * taking it away earlier would stop the drag.
     */
    private final Set<OverlaySlot> lateFocusReleases = new HashSet<>();
    /** The held keys whose press got used by an overlay. */
    private final IntSet usedKeys = new IntOpenHashSet();
    @Nullable
    private Press lastPress;

    /**
     * @param gameShortcuts Finds the keys and mouse buttons that overlays never get.
     * @param heldButtons Tells which mouse buttons are really held right now.
     * @param clock The current time in milliseconds.
     */
    OverlayInput(@NotNull OverlayStack stack, @NotNull Predicate<InputConstants.Key> gameShortcuts, @NotNull IntPredicate heldButtons, @NotNull LongSupplier clock) {
        this.stack = stack;
        this.gameShortcuts = gameShortcuts;
        this.heldButtons = heldButtons;
        this.clock = clock;
    }

    // ---------------------------------------- Mouse ----------------------------------------

    boolean pressButton(@NotNull MouseButtonEvent event) {
        int button = event.button();
        this.presses.remove(button);
        this.screenButtons.remove(button);
        Screen screen = this.stack.getScreen();
        if ((screen == null) || this.gameShortcuts.test(InputConstants.Type.MOUSE.getOrCreate(button))) return false;
        Press press = this.offerPress(event, screen);
        this.lastPress = press;
        if (press != null) {
            this.presses.put(button, press);
        } else {
            this.screenButtons.add(button);
        }
        this.moveFocus(screen, (press != null) ? press.slot : null);
        return press != null;
    }

    @Nullable
    private Press offerPress(@NotNull MouseButtonEvent event, @NotNull Screen screen) {
        long time = this.clock.getAsLong();
        List<OverlaySlot> slots = this.stack.getSlots();
        for (int i = slots.size() - 1; i >= 0; i--) {
            // Remembers the revision from before the overlay gets the press, because it can leave its slot while it handles it
            Press press = new Press(slots.get(i), slots.get(i).getRevision(), event.button(), time);
            if (this.offer(press.slot, screen, listener -> listener.mouseClicked(event, press.isDoubleClickWith(this.lastPress)))) return press;
        }
        return null;
    }

    /**
     * There is only one focus for the overlays and the screen together, and a press moves it to the place where it happened. If the pressed overlay doesn't want the focus, it stays where it is.
     */
    private void moveFocus(@NotNull Screen screen, @Nullable OverlaySlot pressed) {
        if ((pressed != null) && !pressed.isFocused()) return;
        for (OverlaySlot slot : this.stack.getSlots()) {
            if (slot != pressed) slot.releaseFocus();
        }
        if (pressed == null) return;
        this.lateFocusReleases.remove(pressed);
        if (this.stack.getScreen() != screen) {
            // The press opened another screen, and containers only take the focus after their widget handled the press
            this.lateFocusReleases.add(pressed);
        } else {
            screen.clearFocus();
        }
    }

    /**
     * Has to get called when another screen opens, and when the open one moves the focus on its own, for example with the Tab key.
     */
    void moveFocusToScreen() {
        for (OverlaySlot slot : this.stack.getSlots()) {
            if (this.isDraggingIn(slot)) {
                this.lateFocusReleases.add(slot);
            } else {
                slot.releaseFocus();
            }
        }
    }

    /**
     * Some releases never arrive, for example because the window lost its focus, or because the game ignores all input while it leaves a world. Without this, the overlay would still get drags for them. If
     * the release arrives anyway, it still doesn't reach the game, because the press didn't either.
     */
    void dropLostPresses() {
        this.presses.replaceAll((button, press) -> this.heldButtons.test(button) ? press : press.asInactive());
        this.screenButtons.removeIf((IntPredicate)(button -> !this.heldButtons.test(button)));
        this.releaseLateFocus();
    }

    private void releaseLateFocus() {
        this.lateFocusReleases.removeIf(slot -> {
            if (this.isDraggingIn(slot)) return false;
            slot.releaseFocus();
            return true;
        });
    }

    boolean drag(@NotNull MouseButtonEvent event, double deltaX, double deltaY) {
        Press press = this.presses.get(event.button());
        if (press == null) return false;
        if (press.isActive()) press.slot.forceInput(listener -> listener.mouseDragged(event, deltaX, deltaY));
        return true;
    }

    boolean releaseButton(@NotNull MouseButtonEvent event) {
        this.screenButtons.remove(event.button());
        // Has to be gone before the overlay gets the release, because it can cause a new press
        Press press = this.presses.remove(event.button());
        if (press == null) return false;
        if (press.isActive()) press.slot.forceInput(listener -> listener.mouseReleased(event));
        this.releaseLateFocus();
        return true;
    }

    /**
     * True if the user drags something in this overlay right now.
     */
    boolean isDraggingIn(@NotNull OverlaySlot slot) {
        for (Press press : this.presses.values()) {
            if ((press.slot == slot) && press.isActive()) return true;
        }
        return false;
    }

    /**
     * True if the user drags something in the screen right now.
     */
    boolean isDraggingInScreen() {
        return !this.screenButtons.isEmpty();
    }

    boolean scroll(double mouseX, double mouseY, double deltaX, double deltaY) {
        return this.offer(listener -> listener.mouseScrolled(mouseX, mouseY, deltaX, deltaY));
    }

    /**
     * Movement is for everybody, so overlays can't use it up.
     */
    void move(double mouseX, double mouseY) {
        this.offer(listener -> {
            listener.mouseMoved(mouseX, mouseY);
            return false;
        });
    }

    // ---------------------------------------- Keyboard ----------------------------------------

    boolean pressKey(@NotNull KeyEvent event) {
        boolean used = !this.gameShortcuts.test(InputConstants.getKey(event)) && this.offer(listener -> listener.keyPressed(event) || (!event.isEscape() && isTyping(listener)));
        // Repeats belong to the press they come from. Without this, holding Enter in an overlay that closes itself would also press a button of the screen.
        if (event.repeat()) return used || this.usedKeys.contains(event.key());
        if (used) {
            this.usedKeys.add(event.key());
        } else {
            this.usedKeys.remove(event.key());
        }
        return used;
    }

    boolean releaseKey(@NotNull KeyEvent event) {
        if (!this.gameShortcuts.test(InputConstants.getKey(event))) this.offer(listener -> listener.keyReleased(event));
        // When a screen closes, the game presses all keybinds whose keys are held, no matter who used the press. So without a screen, it needs every release, or the player would walk or jump forever.
        return this.usedKeys.remove(event.key()) && (this.stack.getScreen() != null);
    }

    boolean typeCharacter(@NotNull CharacterEvent event) {
        return this.offer(listener -> listener.charTyped(event) || isTyping(listener));
    }

    /**
     * Shows the text that an input method editor (IME) is still working on, which only the active text field needs.
     */
    boolean updatePreedit(@Nullable PreeditEvent event) {
        return this.offer(listener -> {
            if (!isTyping(listener)) return false;
            listener.preeditUpdated(event);
            return true;
        });
    }

    /**
     * True if a text field of the overlay is active. This is how vanilla's {@link Screen#isInputCaptured()} finds out too.
     */
    private static boolean isTyping(@NotNull GuiEventListener listener) {
        if (listener.capturesInput()) return true;
        ComponentPath focusPath = listener.getCurrentFocusPath();
        return (focusPath != null) && focusPath.leafComponent().capturesInput();
    }

    // ---------------------------------------- Offering input ----------------------------------------

    private boolean offer(@NotNull Predicate<GuiEventListener> input) {
        Screen screen = this.stack.getScreen();
        if (screen == null) return false;
        List<OverlaySlot> slots = this.stack.getSlots();
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (this.offer(slots.get(i), screen, input)) return true;
        }
        return false;
    }

    /**
     * Also counts as used if the overlay opened another screen, because that one must not get an input that was meant for the old one.
     */
    private boolean offer(@NotNull OverlaySlot slot, @NotNull Screen screen, @NotNull Predicate<GuiEventListener> input) {
        return slot.offerInput(screen, input) || (this.stack.getScreen() != screen);
    }

    /**
     * A press of a mouse button that got used by an overlay.
     *
     * @param revision The one of the slot at the time of the press.
     * @param time When it happened, in milliseconds.
     */
    private record Press(@NotNull OverlaySlot slot, int revision, int button, long time) {

        private static final int INACTIVE = -1;

        /**
         * False if the overlay isn't in its slot anymore, or if the release got lost. The overlay must not get the rest of the press then, but nobody else gets it either.
         */
        private boolean isActive() {
            return this.revision == this.slot.getRevision();
        }

        @NotNull
        private Press asInactive() {
            return new Press(this.slot, INACTIVE, this.button, this.time);
        }

        private boolean isDoubleClickWith(@Nullable Press last) {
            return (last != null) && (last.slot == this.slot) && (last.revision == this.revision) && (last.button == this.button) && ((this.time - last.time) < DOUBLE_CLICK_MILLIS);
        }

    }

}
