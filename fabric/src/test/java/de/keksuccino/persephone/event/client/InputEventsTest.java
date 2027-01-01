package de.keksuccino.persephone.event.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.input.InputEvent;
import de.keksuccino.persephone.input.InputHook;
import de.keksuccino.persephone.input.InputHooks;
import de.keksuccino.persephone.input.TestInputEvents;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputEventsTest {

    private final List<String> happened = new ArrayList<>();
    private EventType.Listener listener;

    @AfterEach
    void removeListener() {
        if (this.listener != null) this.listener.remove();
    }

    @Test
    void keysHaveTheRightNumbers() {
        this.listen(InputEvents.KEY_PRESSED, "key_id", "key_name", "key_keycode", "key_scancode", "key_modifiers", "is_repeat");
        KeyEvent event = new KeyEvent(InputConstants.KEY_A, InputConstants.KEYCODE_A, InputConstants.MOD_SHIFT, true);
        InputEvents.KEY_PRESSED.fire(new InputEvents.KeyAction(TestInputEvents.createKey(event), InputConstants.getKey(event), "A"));
        assertEquals(List.of("key.keyboard.a|A|" + InputConstants.KEYCODE_A + "|" + InputConstants.KEY_A + "|" + InputConstants.MOD_SHIFT + "|true"), this.happened);
    }

    // Real keys need the system for their name, so they can't get sent in a test
    @ParameterizedTest
    @ValueSource(ints = {0, 400})
    void unknownKeysHaveNoName(int key) {
        this.listen(InputEvents.KEY_PRESSED, "key_id", "key_name", "key_keycode", "key_scancode", "is_repeat");
        TestInputEvents.pressKey(new KeyEvent(key, 7, 0, false));
        assertEquals(List.of("||7|" + key + "|false"), this.happened);
    }

    @Test
    void releasingAKeyIsNoPress() {
        this.listen(InputEvents.KEY_RELEASED, "key_keycode");
        TestInputEvents.pressKey(new KeyEvent(0, 7, 0, false));
        TestInputEvents.releaseKey(new KeyEvent(0, 8, 0, false));
        assertEquals(List.of("8"), this.happened);
    }

    @Test
    void charactersCountOnceAndOnlyInScreens() {
        this.listen(InputEvents.CHARACTER_TYPED, "char");
        TestInputEvents.type('a', false);
        TestInputEvents.type('b', true);
        TestInputEvents.type(0x1F600, true);
        assertEquals(List.of("b", "\uD83D\uDE00"), this.happened);
    }

    @Test
    void turningTheCameraIsNoMovementOfTheCursor() {
        this.listen(InputEvents.MOUSE_MOVED, "mouse_pos_x", "mouse_pos_y", "mouse_move_delta_x", "mouse_move_delta_y");
        TestInputEvents.move(1.0D, 2.0D, 3.0D, 4.0D, false);
        TestInputEvents.move(10.5D, 20.0D, -1.25D, 3.0D, true);
        assertEquals(List.of("10.5|20|-1.25|3"), this.happened);
    }

    @ParameterizedTest
    @CsvSource({InputConstants.MOUSE_BUTTON_LEFT + ",left", InputConstants.MOUSE_BUTTON_RIGHT + ",right", InputConstants.MOUSE_BUTTON_MIDDLE + ",middle", InputConstants.MOUSE_BUTTON_5 + ",5", "12,12"})
    void mouseButtonsHaveNames(int button, String name) {
        this.listen(InputEvents.MOUSE_BUTTON_PRESSED, "button", "mouse_pos_x", "mouse_pos_y");
        TestInputEvents.pressButton(button, 10.0D, 20.5D);
        TestInputEvents.releaseButton(button, 11.0D, 21.5D);
        assertEquals(List.of(name + "|10|20.5"), this.happened);
        this.removeListener();
        this.listen(InputEvents.MOUSE_BUTTON_RELEASED, "button", "mouse_pos_x", "mouse_pos_y");
        TestInputEvents.releaseButton(button, 11.0D, 21.5D);
        assertEquals(List.of(name + "|10|20.5", name + "|11|21.5"), this.happened);
    }

    @Test
    void scrollingCountsWithoutAScreenToo() {
        this.listen(InputEvents.MOUSE_SCROLLED, "scroll_delta_x", "scroll_delta_y", "mouse_pos_x", "mouse_pos_y");
        TestInputEvents.scroll(10.0D, 20.0D, 0.0D, -1.5D);
        assertEquals(List.of("0|-1.5|10|20"), this.happened);
    }

    @Test
    void consumedInputIsNoEvent() {
        this.listen(InputEvents.MOUSE_SCROLLED, "scroll_delta_y");
        InputHook.Listener consumer = InputHooks.MOUSE_SCROLL.before(InputEvent::consume);
        try {
            TestInputEvents.scroll(0.0D, 0.0D, 0.0D, 1.0D);
        } finally {
            consumer.remove();
        }
        assertTrue(this.happened.isEmpty());
        this.listener.remove();
        TestInputEvents.scroll(0.0D, 0.0D, 0.0D, 2.0D);
        assertTrue(this.happened.isEmpty());
    }

    private void listen(EventType<?> event, String... variables) {
        this.listener = EventTrigger.of(event).listen(context -> this.happened.add(String.join("|", Stream.of(variables).map(variable -> context.getVariables().get(variable)).toList())));
    }

}
