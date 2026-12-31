package de.keksuccino.persephone.rendering.overlay;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.input.InputEvent;
import de.keksuccino.persephone.input.InputHooks;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.rendering.GuiUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.util.Util;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Connects the overlays to the game. Never call this yourself, use {@link ScreenOverlays}.
 */
@ApiStatus.Internal
public final class OverlayHooks {

    private static final OverlayInput INPUT = new OverlayInput(ScreenOverlays.STACK, OverlayHooks::isGameShortcut, MouseInput::isDown, Util::getMillis);
    private static final OverlayRenderer RENDERER = new OverlayRenderer(ScreenOverlays.STACK, INPUT);

    private OverlayHooks() {
    }

    /**
     * Has to get called once while the client starts.
     */
    public static void startListening() {
        ClientHooks.TICK_START.register(INPUT::dropLostPresses);
        ClientHooks.TICK_START.register(ScreenOverlays.STACK::tick);
        InputHooks.MOUSE_PRESS.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.pressButton(event.getEvent())));
        InputHooks.MOUSE_RELEASE.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.releaseButton(event.getEvent())));
        InputHooks.MOUSE_DRAG.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.drag(event.getEvent(), event.getDeltaX(), event.getDeltaY())));
        InputHooks.MOUSE_SCROLL.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.scroll(event.getX(), event.getY(), event.getDeltaX(), event.getDeltaY())));
        InputHooks.MOUSE_MOVE.before(ScreenOverlays.INPUT_PRIORITY, event -> INPUT.move(event.getX(), event.getY()));
        InputHooks.KEY_PRESS.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.pressKey(event.getEvent())));
        InputHooks.KEY_RELEASE.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.releaseKey(event.getEvent())));
        InputHooks.CHARACTER.before(ScreenOverlays.INPUT_PRIORITY, event -> consumeIf(event, INPUT.typeCharacter(event.getEvent())));
        InputHooks.onFocusLost(INPUT::dropLostPresses);
    }

    private static void consumeIf(@NotNull InputEvent event, boolean used) {
        if (used) event.consume();
    }

    /**
     * The game checks these before it gives the input to the screen, so they also work while the user types.
     */
    private static boolean isGameShortcut(@NotNull InputConstants.Key key) {
        Options options = Minecraft.getInstance().options;
        return options.keyFullscreen.matches(key) || options.keyScreenshot.matches(key);
    }

    /**
     * Has to get called after the old screen got removed and before the new one gets initialized. Vanilla stops all text input there, and the new screen can already start it again for its own text field.
     */
    public static void onScreenChange() {
        INPUT.moveFocusToScreen();
    }

    /**
     * Has to get called when a screen gives one of its widgets the focus without a click, for example with the Tab key, or when it gets initialized again after the size of the window changed.
     */
    public static void onScreenFocusChange(@NotNull Screen screen) {
        // Mods can show screens inside of other things
        if (screen == GuiUtils.getScreen()) INPUT.moveFocusToScreen();
    }

    /**
     * @return If a text field of an overlay used it, so the screen must not get it.
     */
    public static boolean updatePreedit(@Nullable PreeditEvent event) {
        return INPUT.updatePreedit(event);
    }

    public static void beforeScreen(@NotNull GuiGraphicsExtractor graphics) {
        RENDERER.beforeScreen(graphics);
    }

    /**
     * Has to get called after everything that belongs to the screen got drawn, also what other mods add to it with the events of the mod loader.
     */
    public static void afterScreen(@NotNull GuiGraphicsExtractor graphics) {
        RENDERER.afterScreen(graphics);
    }

}
