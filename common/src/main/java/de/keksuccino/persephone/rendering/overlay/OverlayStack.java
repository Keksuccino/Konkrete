package de.keksuccino.persephone.rendering.overlay;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * The slots in their order, which starts with the bottom one.
 */
final class OverlayStack {

    private final Supplier<@Nullable Screen> screenSupplier;
    /** Never gets changed, only replaced, so overlays can add and remove slots while something goes through all of them. */
    private volatile List<OverlaySlot> slots;

    /**
     * @param screenSupplier The screen that overlays are visible on right now, or NULL if there is none.
     * @param permanentSlots The slots that exist from the start.
     */
    OverlayStack(@NotNull Supplier<@Nullable Screen> screenSupplier, @NotNull List<OverlaySlot> permanentSlots) {
        this.screenSupplier = screenSupplier;
        this.slots = List.copyOf(permanentSlots);
        for (OverlaySlot slot : this.slots) slot.setStack(this);
    }

    /**
     * @param indexFinder Gets the current slots and returns the index of the new one.
     */
    @NotNull
    synchronized OverlaySlot add(@NotNull Identifier id, @NotNull ToIntFunction<List<OverlaySlot>> indexFinder) {
        if (this.get(id) != null) throw new IllegalArgumentException("[PERSEPHONE] There already is an overlay slot with this ID: " + id);
        OverlaySlot slot = new OverlaySlot(id, false);
        List<OverlaySlot> changed = new ArrayList<>(this.slots);
        changed.add(indexFinder.applyAsInt(this.slots), slot);
        slot.setStack(this);
        this.slots = List.copyOf(changed);
        return slot;
    }

    void remove(@NotNull OverlaySlot slot) {
        synchronized (this) {
            List<OverlaySlot> changed = new ArrayList<>(this.slots);
            if (!changed.remove(slot)) return;
            this.slots = List.copyOf(changed);
        }
        // Not while holding the lock, because this can call the overlay
        slot.setStack(null);
    }

    /**
     * @throws IllegalArgumentException If the slot isn't in the list.
     */
    static int indexOf(@NotNull List<OverlaySlot> slots, @NotNull OverlaySlot slot) {
        int index = slots.indexOf(slot);
        if (index < 0) throw new IllegalArgumentException("[PERSEPHONE] The overlay slot '" + slot.getId() + "' got removed, so nothing can get added next to it!");
        return index;
    }

    @Nullable
    OverlaySlot get(@NotNull Identifier id) {
        for (OverlaySlot slot : this.slots) {
            if (slot.getId().equals(id)) return slot;
        }
        return null;
    }

    @NotNull
    List<OverlaySlot> getSlots() {
        return this.slots;
    }

    @Nullable
    Screen getScreen() {
        return this.screenSupplier.get();
    }

    void tick() {
        for (OverlaySlot slot : this.slots) slot.tick();
    }

    /**
     * Finds the top overlay that the mouse is over.
     *
     * @return Its index in the given slots, or -1 if the mouse is only over the screen.
     */
    static int findHovered(@NotNull List<OverlaySlot> slots, @NotNull Screen screen, double mouseX, double mouseY) {
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (slots.get(i).offerInput(screen, listener -> listener.isMouseOver(mouseX, mouseY))) return i;
        }
        return -1;
    }

}
