package de.keksuccino.persephone.rendering.overlay;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinGuiGraphicsExtractor;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Updatable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Draws the overlays above the screen.
 *
 * <p>If the mouse is over an overlay, everything below it gets drawn without the mouse, so nothing there lights up. The exception is everything that the user drags right now. Many things calculate
 * what a drag does from the position they get while they are drawn, and without the mouse, that's the corner of the window.</p>
 */
final class OverlayRenderer {

    private final OverlayStack stack;
    private final OverlayInput input;

    OverlayRenderer(@NotNull OverlayStack stack, @NotNull OverlayInput input) {
        this.stack = stack;
        this.input = input;
    }

    void beforeScreen(@NotNull GuiGraphicsExtractor graphics) {
        Screen screen = this.stack.getScreen();
        if ((screen == null) || this.input.isDraggingInScreen() || isCarryingItem(screen)) return;
        if (OverlayStack.findHovered(this.stack.getSlots(), screen, graphics.mouseX(), graphics.mouseY()) >= 0) setMouseHidden(graphics, true);
    }

    /**
     * Items that stick to the mouse work without holding a button, but they also get drawn at its position.
     */
    private static boolean isCarryingItem(@NotNull Screen screen) {
        return (screen instanceof AbstractContainerScreen<?> containerScreen) && !containerScreen.getMenu().getCarried().isEmpty();
    }

    void afterScreen(@NotNull GuiGraphicsExtractor graphics) {
        // Nothing else hides the mouse at this point, vanilla only does it while it draws something
        setMouseHidden(graphics, false);
        Screen screen = this.stack.getScreen();
        if (screen == null) return;
        List<OverlaySlot> slots = this.stack.getSlots();
        int hovered = OverlayStack.findHovered(slots, screen, graphics.mouseX(), graphics.mouseY());
        boolean anyVisible = false;
        for (int i = 0; i < slots.size(); i++) {
            Renderable overlay = getVisibleOverlay(slots.get(i), screen);
            if (overlay == null) continue;
            if (!anyVisible) clearDeferredElements(graphics);
            anyVisible = true;
            setMouseHidden(graphics, (i < hovered) && !this.input.isDraggingIn(slots.get(i)));
            extractOverlay(graphics, slots.get(i), overlay);
        }
        setMouseHidden(graphics, false);
        // The tooltips of the overlays. The ones of the screen are already done.
        if (anyVisible) graphics.extractDeferredElements();
    }

    @Nullable
    private static Renderable getVisibleOverlay(@NotNull OverlaySlot slot, @NotNull Screen screen) {
        Renderable overlay = slot.getOverlay();
        return ((overlay != null) && slot.isVisibleOn(screen)) ? overlay : null;
    }

    private static void extractOverlay(@NotNull GuiGraphicsExtractor graphics, @NotNull OverlaySlot slot, @NotNull Renderable overlay) {
        // Everything in a new stratum is above everything from before, no matter where it is
        graphics.nextStratum();
        try {
            if (overlay instanceof Updatable updatable) updatable.update(graphics.deltaTracker());
            overlay.extractRenderState(graphics);
        } catch (Throwable t) {
            CrashReport report = CrashReport.forThrowable(t, "Rendering screen overlay");
            CrashReportCategory category = report.addCategory("Screen overlay details");
            category.setDetail("Slot", slot.getId());
            category.setDetail("Overlay name", () -> overlay.getClass().getName());
            throw new ReportedException(report);
        }
    }

    private static void setMouseHidden(@NotNull GuiGraphicsExtractor graphics, boolean hidden) {
        ((AccessorMixinGuiGraphicsExtractor)graphics).set_mouseSuppressed_Persephone(hidden);
    }

    /**
     * Vanilla keeps these after it drew the ones of the screen, because it only does that once per frame. Without this, they would get drawn a second time above the overlays.
     */
    private static void clearDeferredElements(@NotNull GuiGraphicsExtractor graphics) {
        AccessorMixinGuiGraphicsExtractor accessor = (AccessorMixinGuiGraphicsExtractor)graphics;
        accessor.set_hoveredTextStyle_Persephone(null);
        accessor.set_clickableTextStyle_Persephone(null);
        accessor.set_preeditOverlay_Persephone(null);
    }

}
