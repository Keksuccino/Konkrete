package de.keksuccino.persephone.rendering.glsl;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.InputHooks;
import de.keksuccino.persephone.input.KeyInputEvent;
import de.keksuccino.persephone.input.MouseInput;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.function.IntPredicate;

/**
 * Remembers everything the user does with the mouse and the keyboard since the start of the game, for all shaders together.
 */
@ApiStatus.Internal
public final class GlslInputTracker {

    static final int BUTTON_COUNT = 4;

    static final int KEY_RELEASED = 0;
    static final int KEY_PRESSED = 1;
    static final int KEY_REPEATED = 2;

    static final GlslInputTracker INSTANCE = new GlslInputTracker();

    private final boolean[] buttonsDown = new boolean[BUTTON_COUNT];
    private final int[] clickCounts = new int[BUTTON_COUNT];
    private final int[] releaseCounts = new int[BUTTON_COUNT];
    private boolean clicked;
    private double clickX;
    private double clickY;
    private double totalMoveX;
    private double totalMoveY;
    private double totalScrollX;
    private double totalScrollY;
    private int key = -1;
    private int keycode = -1;
    private int keyModifiers;
    private int keyAction = KEY_RELEASED;
    private int keyEventCount;
    private int character = -1;
    private int characterCount;

    GlslInputTracker() {
    }

    /**
     * Has to get called once while the client starts, because shaders also see the input from before they got rendered for the first time.
     */
    public static void startListening() {
        InputHooks.MOUSE_PRESS.after(event -> INSTANCE.pressButton(toShaderButton(event.getButton()), event.getX(), event.getY()));
        InputHooks.MOUSE_RELEASE.after(event -> INSTANCE.releaseButton(toShaderButton(event.getButton())));
        // Shaders only react to movement of the cursor, not to the player looking around
        InputHooks.MOUSE_MOVE.after(event -> {
            if (event.reachedScreen()) INSTANCE.move(event.getDeltaX(), event.getDeltaY());
        });
        // These come before everything that can consume them, so shaders also see scrolling and typing that something else uses
        InputHooks.MOUSE_SCROLL.before(Integer.MAX_VALUE, event -> INSTANCE.scroll(event.getDeltaX(), event.getDeltaY()));
        InputHooks.CHARACTER.before(Integer.MAX_VALUE, event -> INSTANCE.typeCharacter(event.getCodePoint()));
        InputHooks.KEY_PRESS.after(event -> INSTANCE.changeKey(event, event.isRepeat() ? KEY_REPEATED : KEY_PRESSED));
        InputHooks.KEY_RELEASE.after(event -> INSTANCE.changeKey(event, KEY_RELEASED));
    }

    private void changeKey(@NotNull KeyInputEvent event, int action) {
        this.changeKey(event.getKey(), event.getKeycode(), event.getModifiers(), action);
    }

    /**
     * Adds clicks that got consumed by something else. The buttons still count as pressed then, but there was no event for them. The same goes for releases.
     */
    void syncButtons() {
        this.syncButtons(MouseInput::isDown, MouseInput.getX(), MouseInput.getY());
    }

    void syncButtons(@NotNull IntPredicate buttonStates, double mouseX, double mouseY) {
        for (int button = 0; button < BUTTON_COUNT; button++) {
            boolean down = buttonStates.test(toGameButton(button));
            if (down == this.buttonsDown[button]) continue;
            if (down) {
                this.pressButton(button, mouseX, mouseY);
            } else {
                this.releaseButton(button);
            }
        }
    }

    /**
     * Buttons with a number that shaders don't know get ignored, here and in all other methods.
     */
    void pressButton(int button, double mouseX, double mouseY) {
        if ((button < 0) || (button >= BUTTON_COUNT)) return;
        this.buttonsDown[button] = true;
        this.clickCounts[button]++;
        if (button != 0) return;
        this.clicked = true;
        this.clickX = mouseX;
        this.clickY = mouseY;
    }

    void releaseButton(int button) {
        if ((button < 0) || (button >= BUTTON_COUNT)) return;
        this.buttonsDown[button] = false;
        this.releaseCounts[button]++;
    }

    void move(double deltaX, double deltaY) {
        this.totalMoveX += deltaX;
        this.totalMoveY += deltaY;
    }

    void scroll(double deltaX, double deltaY) {
        this.totalScrollX += deltaX;
        this.totalScrollY += deltaY;
    }

    void changeKey(int key, int keycode, int modifiers, int action) {
        this.key = key;
        this.keycode = keycode;
        this.keyModifiers = modifiers;
        this.keyAction = action;
        this.keyEventCount++;
    }

    void typeCharacter(int codePoint) {
        this.character = codePoint;
        this.characterCount++;
    }

    /**
     * Shaders count the left, right and middle button from 0, while the middle one comes before the right one in the game.
     */
    static int toShaderButton(int gameButton) {
        return switch (gameButton) {
            case InputConstants.MOUSE_BUTTON_LEFT -> 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
            default -> gameButton - 1;
        };
    }

    static int toGameButton(int shaderButton) {
        return switch (shaderButton) {
            case 0 -> InputConstants.MOUSE_BUTTON_LEFT;
            case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
            case 2 -> InputConstants.MOUSE_BUTTON_MIDDLE;
            default -> shaderButton + 1;
        };
    }

    boolean isButtonDown(int button) {
        return this.buttonsDown[button];
    }

    int getClickCount(int button) {
        return this.clickCounts[button];
    }

    int getReleaseCount(int button) {
        return this.releaseCounts[button];
    }

    /**
     * If the left button got clicked at least once.
     */
    boolean hasClicked() {
        return this.clicked;
    }

    /**
     * Where the left button got clicked the last time, in GUI units.
     */
    double getClickX() {
        return this.clickX;
    }

    double getClickY() {
        return this.clickY;
    }

    /**
     * Everything the mouse moved so far, in GUI units.
     */
    double getTotalMoveX() {
        return this.totalMoveX;
    }

    double getTotalMoveY() {
        return this.totalMoveY;
    }

    double getTotalScrollX() {
        return this.totalScrollX;
    }

    double getTotalScrollY() {
        return this.totalScrollY;
    }

    int getKey() {
        return this.key;
    }

    int getKeycode() {
        return this.keycode;
    }

    int getKeyModifiers() {
        return this.keyModifiers;
    }

    int getKeyAction() {
        return this.keyAction;
    }

    int getKeyEventCount() {
        return this.keyEventCount;
    }

    int getCharacter() {
        return this.character;
    }

    int getCharacterCount() {
        return this.characterCount;
    }

}
