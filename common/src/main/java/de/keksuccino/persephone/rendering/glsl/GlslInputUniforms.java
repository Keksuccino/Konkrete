package de.keksuccino.persephone.rendering.glsl;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;

/**
 * The mouse and the keyboard as a single shader sees them. The {@link GlslInputTracker} is the same for all shaders, so this remembers what already happened before the last frame of the shader.
 */
final class GlslInputUniforms {

    @Nullable
    private GlslInputTracker tracker;
    private double mouseX;
    private double mouseY;
    private double oldMoveX;
    private double oldMoveY;
    private double oldScrollX;
    private double oldScrollY;
    private double moveX;
    private double moveY;
    private double scrollX;
    private double scrollY;
    private boolean held;
    private double heldX;
    private double heldY;

    /**
     * Has to get called once per frame, before the values get written.
     *
     * @param tracker NULL if the shader shouldn't see any input.
     */
    void update(@Nullable GlslInputTracker tracker, @NotNull GlslArea area, double mouseX, double mouseY) {
        if (tracker == null) {
            this.reset();
            return;
        }
        if (this.tracker != tracker) {
            // Everything that happened before isn't new for the shader
            this.tracker = tracker;
            this.oldMoveX = tracker.getTotalMoveX();
            this.oldMoveY = tracker.getTotalMoveY();
            this.oldScrollX = tracker.getTotalScrollX();
            this.oldScrollY = tracker.getTotalScrollY();
        }
        this.mouseX = area.toLocalX(mouseX);
        this.mouseY = area.toLocalY(mouseY);
        this.moveX = tracker.getTotalMoveX() - this.oldMoveX;
        this.moveY = tracker.getTotalMoveY() - this.oldMoveY;
        this.scrollX = tracker.getTotalScrollX() - this.oldScrollX;
        this.scrollY = tracker.getTotalScrollY() - this.oldScrollY;
        this.oldMoveX = tracker.getTotalMoveX();
        this.oldMoveY = tracker.getTotalMoveY();
        this.oldScrollX = tracker.getTotalScrollX();
        this.oldScrollY = tracker.getTotalScrollY();
        if (tracker.isButtonDown(0)) {
            this.held = true;
            this.heldX = this.mouseX;
            this.heldY = this.mouseY;
        }
    }

    void reset() {
        this.tracker = null;
        this.held = false;
    }

    /**
     * Without input, the mouse is in the bottom left corner of the area and nothing ever happened.
     *
     * @param onlyWhileHeld If {@code iMouse} only changes while the left button is held.
     */
    void write(@NotNull ByteBuffer target, @NotNull GlslArea area, boolean onlyWhileHeld) {
        GlslInputTracker tracker = this.tracker;
        if (tracker == null) {
            GlslBuiltIn.KEY_EVENT.putInt(target, -1, -1, 0, GlslInputTracker.KEY_RELEASED);
            GlslBuiltIn.CHAR_EVENT.putInt(target, -1, 0, 0, 0);
            return;
        }
        double clickX = tracker.hasClicked() ? area.toLocalX(tracker.getClickX()) : 0.0D;
        double clickY = tracker.hasClicked() ? area.toLocalY(tracker.getClickY()) : 0.0D;
        double x = this.mouseX;
        double y = this.mouseY;
        if (onlyWhileHeld) {
            x = this.held ? this.heldX : clickX;
            y = this.held ? this.heldY : clickY;
        }
        // Shaders find out if the button is held by the sign of the click position
        boolean down = tracker.isButtonDown(0);
        GlslBuiltIn.SHADERTOY_MOUSE.put(target, (float)x, (float)y, (float)(down ? clickX : -Math.abs(clickX)), (float)(down ? clickY : -Math.abs(clickY)));
        GlslBuiltIn.MOUSE.put(target, (float)this.mouseX, (float)this.mouseY, (float)(this.mouseX / area.width()), (float)(this.mouseY / area.height()));
        GlslBuiltIn.MOUSE_DELTA.put(target, (float)(this.moveX * area.guiScale()), (float)(-this.moveY * area.guiScale()));
        GlslBuiltIn.MOUSE_BUTTONS.putInt(target, down ? 1 : 0, tracker.isButtonDown(1) ? 1 : 0, tracker.isButtonDown(2) ? 1 : 0, tracker.isButtonDown(3) ? 1 : 0);
        GlslBuiltIn.MOUSE_CLICK_COUNT.putInt(target, tracker.getClickCount(0), tracker.getClickCount(1), tracker.getClickCount(2), tracker.getClickCount(3));
        GlslBuiltIn.MOUSE_RELEASE_COUNT.putInt(target, tracker.getReleaseCount(0), tracker.getReleaseCount(1), tracker.getReleaseCount(2), tracker.getReleaseCount(3));
        GlslBuiltIn.MOUSE_SCROLL.put(target, (float)this.scrollX, (float)this.scrollY);
        GlslBuiltIn.MOUSE_SCROLL_TOTAL.put(target, (float)tracker.getTotalScrollX(), (float)tracker.getTotalScrollY());
        GlslBuiltIn.KEY_EVENT.putInt(target, tracker.getKey(), tracker.getKeycode(), tracker.getKeyModifiers(), tracker.getKeyAction());
        GlslBuiltIn.KEY_EVENT_COUNT.putInt(target, tracker.getKeyEventCount());
        GlslBuiltIn.CHAR_EVENT.putInt(target, tracker.getCharacter(), 0, 0, 0);
        GlslBuiltIn.CHAR_EVENT_COUNT.putInt(target, tracker.getCharacterCount());
    }

}
