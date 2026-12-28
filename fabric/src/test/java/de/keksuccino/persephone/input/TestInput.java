package de.keksuccino.persephone.input;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * Sends input to the listeners of {@link InputHooks}, like the running game does it.
 */
public final class TestInput {

    private TestInput() {
    }

    public static void pressKey(int key, int keycode) {
        send(InputHooks.KEY_PRESS, new KeyInputEvent(null, new KeyEvent(key, keycode, 0, false)));
    }

    public static void click(int button, double x, double y) {
        send(InputHooks.MOUSE_PRESS, new MouseButtonInputEvent(null, x, y, new MouseButtonInfo(button, 0)));
        send(InputHooks.MOUSE_RELEASE, new MouseButtonInputEvent(null, x, y, new MouseButtonInfo(button, 0)));
    }

    private static <E extends InputEvent> void send(InputHook<E> hook, E event) {
        InputDispatcher.finish(hook.start(event));
    }

}
