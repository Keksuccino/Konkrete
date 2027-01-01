package de.keksuccino.persephone.input;

import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * Sends all kinds of input through {@link InputHooks}, like the running game does it, also with everything that a screen does with it.
 */
public final class TestInputEvents {

    private TestInputEvents() {
    }

    public static KeyInputEvent createKey(KeyEvent event) {
        return new KeyInputEvent(null, event);
    }

    public static void pressKey(KeyEvent event) {
        send(InputHooks.KEY_PRESS, createKey(event), false);
    }

    public static void releaseKey(KeyEvent event) {
        send(InputHooks.KEY_RELEASE, createKey(event), false);
    }

    public static void type(int codePoint, boolean reachesScreen) {
        send(InputHooks.CHARACTER, new CharacterInputEvent(null, new CharacterEvent(codePoint)), reachesScreen);
    }

    public static void move(double x, double y, double deltaX, double deltaY, boolean reachesScreen) {
        send(InputHooks.MOUSE_MOVE, new MouseMoveInputEvent(null, x, y, deltaX, deltaY), reachesScreen);
    }

    public static void pressButton(int button, double x, double y) {
        send(InputHooks.MOUSE_PRESS, new MouseButtonInputEvent(null, x, y, new MouseButtonInfo(button, 0)), false);
    }

    public static void releaseButton(int button, double x, double y) {
        send(InputHooks.MOUSE_RELEASE, new MouseButtonInputEvent(null, x, y, new MouseButtonInfo(button, 0)), false);
    }

    public static void scroll(double x, double y, double deltaX, double deltaY) {
        send(InputHooks.MOUSE_SCROLL, new MouseScrollInputEvent(null, x, y, deltaX, deltaY), false);
    }

    private static <E extends InputEvent> void send(InputHook<E> hook, E event, boolean reachesScreen) {
        hook.start(event);
        if (event.isConsumed()) return;
        if (reachesScreen) InputDispatcher.trackScreen(event, false);
        InputDispatcher.finish(event);
    }

}
