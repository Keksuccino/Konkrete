package de.keksuccino.persephone.rendering.overlay;

import de.keksuccino.persephone.rendering.overlay.TestOverlays.TestOverlay;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static de.keksuccino.persephone.rendering.overlay.TestOverlays.createScreen;
import static de.keksuccino.persephone.rendering.overlay.TestOverlays.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverlayStackTest {

    private final AtomicReference<Screen> screen = new AtomicReference<>(createScreen());
    private final OverlayStack stack = new OverlayStack(this.screen::get, List.of());

    @Test
    void slotsGoWhereTheyGotAdded() {
        OverlaySlot first = this.add("first");
        this.stack.add(id("bottom"), slots -> 0);
        this.add("top");
        this.stack.add(id("above"), slots -> OverlayStack.indexOf(slots, first) + 1);
        this.stack.add(id("below"), slots -> OverlayStack.indexOf(slots, first));
        assertEquals(List.of(id("bottom"), id("below"), id("first"), id("above"), id("top")), this.stack.getSlots().stream().map(OverlaySlot::getId).toList());
        assertSame(first, this.stack.get(id("first")));
    }

    @Test
    void idsAreUniqueUntilTheirSlotGetsRemoved() {
        OverlaySlot slot = this.add("slot");
        assertThrows(IllegalArgumentException.class, () -> this.add("slot"));
        slot.remove();
        slot.remove();
        assertNull(this.stack.get(id("slot")));
        assertThrows(IllegalArgumentException.class, () -> OverlayStack.indexOf(this.stack.getSlots(), slot));
        OverlaySlot replacement = this.add("slot");
        // The old one must not affect the new one
        slot.remove();
        assertSame(replacement, this.stack.get(id("slot")));
    }

    @Test
    void rulesStayWhenTheOverlayChanges() {
        Screen other = createScreen();
        OverlaySlot slot = this.add("slot").visibleWhen(screen -> screen == other);
        assertFalse(slot.isVisible());
        slot.setOverlay(new TestOverlay());
        assertFalse(slot.isVisible());
        this.screen.set(other);
        assertTrue(slot.isVisible());
        slot.setOverlay(null);
        assertFalse(slot.isVisible());
        this.screen.set(createScreen());
        slot.setOverlay(new TestOverlay());
        assertFalse(slot.isVisible());
        slot.visibleWhen(null);
        assertTrue(slot.isVisible());
        this.screen.set(null);
        assertFalse(slot.isVisible());
    }

    @Test
    void removedSlotsLoseTheirOverlay() {
        TestOverlay overlay = new TestOverlay();
        overlay.focused = true;
        OverlaySlot slot = this.add("slot").setOverlay(overlay);
        slot.remove();
        assertNull(slot.getOverlay());
        assertFalse(overlay.focused);
        slot.setOverlay(new TestOverlay());
        assertFalse(slot.isVisible());
    }

    @Test
    void invisibleOverlaysTickAndBrokenOnesDontStopTheOthers() {
        TestOverlay hidden = new TestOverlay();
        TestOverlay normal = new TestOverlay();
        this.add("hidden").visibleWhen(screen -> false).setOverlay(hidden);
        this.add("broken").setOverlay(new TestOverlay() {
            @Override
            public void tick() {
                throw new IllegalStateException("Expected");
            }
        });
        this.add("normal").setOverlay(normal);
        this.screen.set(null);
        this.stack.tick();
        this.stack.tick();
        assertEquals(2, hidden.ticks);
        assertEquals(2, normal.ticks);
    }

    @Test
    void overlaysCanRemoveSlotsWhileTheyTick() {
        TestOverlay removed = new TestOverlay();
        OverlaySlot removedSlot = this.stack.add(id("removed"), List::size);
        this.stack.add(id("remover"), slots -> 0).setOverlay(new TestOverlay() {
            @Override
            public void tick() {
                removedSlot.remove();
            }
        });
        removedSlot.setOverlay(removed);
        this.stack.tick();
        assertEquals(0, removed.ticks);
        assertEquals(1, this.stack.getSlots().size());
    }

    @Test
    void onlyTheTopOverlayThatTakesInputCanBeHovered() {
        TestOverlay lower = new TestOverlay();
        TestOverlay upper = new TestOverlay();
        this.add("lower").setOverlay(lower);
        OverlaySlot upperSlot = this.add("upper").setOverlay(upper);
        assertEquals(-1, this.findHovered());
        lower.hovered = true;
        assertEquals(0, this.findHovered());
        upper.hovered = true;
        assertEquals(1, this.findHovered());
        upperSlot.inputWhen(screen -> false);
        assertEquals(0, this.findHovered());
    }

    @Test
    void brokenRulesHideTheOverlay() {
        OverlaySlot slot = this.add("slot").setOverlay(new TestOverlay()).visibleWhen(screen -> { throw new IllegalStateException("Expected"); });
        assertFalse(slot.isVisible());
    }

    @Test
    void reservedSlotsAreInTheRightOrderAndAlwaysStay() {
        List<OverlaySlot> slots = ScreenOverlays.getAll();
        List<OverlaySlot> layers = List.of(ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_BROWSER_INPUT, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_1, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_9, ReservedOverlaySlots.RESERVED_FOR_DRIPPY_EDIT_TAB, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_PIP_WINDOWS, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_DEBUG_OVERLAY, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_MENU_BAR, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_EDITOR_MENU_BAR, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_10, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_CONTEXT_MENUS, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_20, ReservedOverlaySlots.RESERVED_FOR_FANCYMENU_TOOLTIPS);
        assertEquals(List.of(0, 1, 9, 10, 11, 12, 13, 14, 15, 25, 26, 36), layers.stream().map(slots::indexOf).toList());
        for (OverlaySlot slot : ReservedOverlaySlots.getAll()) assertThrows(UnsupportedOperationException.class, slot::remove);
        assertEquals(slots, ScreenOverlays.getAll());
    }

    private OverlaySlot add(String name) {
        return this.stack.add(id(name), List::size);
    }

    private int findHovered() {
        return OverlayStack.findHovered(this.stack.getSlots(), this.screen.get(), 0.0D, 0.0D);
    }

}
