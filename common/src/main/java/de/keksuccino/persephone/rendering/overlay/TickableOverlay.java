package de.keksuccino.persephone.rendering.overlay;

/**
 * An overlay that ticks, see {@link ScreenOverlays}. Overlays that don't need that can leave this interface out.
 */
public interface TickableOverlay {

    /**
     * Runs 20 times per second as long as the overlay is in an {@link OverlaySlot}, <b>also while it's invisible</b>, for example because no screen is open. Check {@link OverlaySlot#isVisible()} to
     * skip work that nobody sees.
     */
    void tick();

}
