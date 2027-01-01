package de.keksuccino.persephone.event.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.input.CharacterInputEvent;
import de.keksuccino.persephone.input.InputEvent;
import de.keksuccino.persephone.input.InputHook;
import de.keksuccino.persephone.input.InputHooks;
import de.keksuccino.persephone.input.KeyInput;
import de.keksuccino.persephone.input.KeyInputEvent;
import de.keksuccino.persephone.input.MouseButtonInputEvent;
import de.keksuccino.persephone.input.MouseMoveInputEvent;
import de.keksuccino.persephone.input.MouseScrollInputEvent;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Function;

/**
 * Events about the keyboard and the mouse. They happen right after Minecraft and the open screen handled the input. Input that got {@linkplain InputEvent#consume() consumed} before that, for example by an overlay above the screen, is
 * no event.
 *
 * <p>Code mostly wants {@link InputHooks} instead, which can also take the input away from the game. These events are the same for the setups of users.</p>
 */
public final class InputEvents {

    private static final Parameter KEY_ID = SharedVariables.builder("key_id", ParameterType.TEXT).example("key.keyboard.g").optional().build();
    private static final Parameter KEY_NAME = SharedVariables.builder("key_name", ParameterType.TEXT).example("G").optional().build();
    private static final Parameter KEY_KEYCODE = SharedVariables.builder("key_keycode", ParameterType.INTEGER).example("103").build();
    private static final Parameter KEY_SCANCODE = SharedVariables.builder("key_scancode", ParameterType.INTEGER).example("10").build();
    private static final Parameter KEY_MODIFIERS = SharedVariables.builder("key_modifiers", ParameterType.INTEGER).example("1").build();
    private static final Parameter BUTTON = SharedVariables.builder("button", ParameterType.CHOICE).options("left", "right", "middle", "4", "5", "6", "7", "8").build();
    private static final Parameter MOUSE_POS_X = SharedVariables.builder("mouse_pos_x", ParameterType.DECIMAL).example("213.5").build();
    private static final Parameter MOUSE_POS_Y = SharedVariables.builder("mouse_pos_y", ParameterType.DECIMAL).example("120").build();

    /**
     * A key got pressed, in a screen or in a world. Also happens again and again while the key is held, see {@link KeyInputEvent#isRepeat()}, and while the player types into a text field.
     */
    public static final EventType<KeyAction> KEY_PRESSED = keyBuilder("keyboard_key_pressed", InputHooks.KEY_PRESS)
            .variable("is_repeat", ParameterType.BOOLEAN, action -> Boolean.toString(action.input().isRepeat()))
            .build();

    /**
     * A key got released, in a screen or in a world. Not every pressed key gets one, see {@link InputHooks#KEY_RELEASE}.
     */
    public static final EventType<KeyAction> KEY_RELEASED = keyBuilder("keyboard_key_released", InputHooks.KEY_RELEASE).build();

    /**
     * The open screen got a typed character. That only happens while a text field is active. Happens once for every character, also for the ones that don't fit into a single {@code char}, like emojis.
     */
    public static final EventType<CharacterInputEvent> CHARACTER_TYPED = ClientEvents.<CharacterInputEvent>builder("character_typed", Category.INPUT, Availability.EVERYWHERE)
            .variable(Parameter.builder("char", ParameterType.TEXT).example("g").build(), input -> Character.toString(input.getCodePoint()))
            .source(after(InputHooks.CHARACTER, InputEvents::onlyInScreens))
            .legacyIdentifiers("keyboard_char_typed")
            .build();

    /**
     * The cursor moved while a screen is open, at most once per frame. Turning the camera in a world is no event.
     */
    public static final EventType<MouseMoveInputEvent> MOUSE_MOVED = ClientEvents.<MouseMoveInputEvent>builder("mouse_moved", Category.INPUT, Availability.EVERYWHERE)
            .variable(MOUSE_POS_X, input -> ParameterSyntax.write(input.getX()))
            .variable(MOUSE_POS_Y, input -> ParameterSyntax.write(input.getY()))
            .variable(Parameter.builder("mouse_move_delta_x", ParameterType.DECIMAL).example("2.5").build(), input -> ParameterSyntax.write(input.getDeltaX()))
            .variable(Parameter.builder("mouse_move_delta_y", ParameterType.DECIMAL).example("-1").build(), input -> ParameterSyntax.write(input.getDeltaY()))
            .source(after(InputHooks.MOUSE_MOVE, InputEvents::onlyInScreens))
            .build();

    /**
     * A mouse button got pressed, in a screen or in a world.
     */
    public static final EventType<MouseButtonInputEvent> MOUSE_BUTTON_PRESSED = mouseButtonBuilder("mouse_button_pressed", InputHooks.MOUSE_PRESS).legacyIdentifiers("mouse_button_clicked").build();

    /**
     * A mouse button got released, in a screen or in a world. Not every pressed button gets one, see {@link InputHooks#MOUSE_RELEASE}.
     */
    public static final EventType<MouseButtonInputEvent> MOUSE_BUTTON_RELEASED = mouseButtonBuilder("mouse_button_released", InputHooks.MOUSE_RELEASE).build();

    /**
     * The mouse wheel got turned, in a screen or in a world. Scroll gestures of trackpads count too, and make this happen many times with small distances.
     */
    public static final EventType<MouseScrollInputEvent> MOUSE_SCROLLED = ClientEvents.<MouseScrollInputEvent>builder("mouse_scrolled", Category.INPUT, Availability.EVERYWHERE)
            .variable(Parameter.builder("scroll_delta_x", ParameterType.DECIMAL).example("0").build(), input -> ParameterSyntax.write(input.getDeltaX()))
            .variable(Parameter.builder("scroll_delta_y", ParameterType.DECIMAL).example("-1").build(), input -> ParameterSyntax.write(input.getDeltaY()))
            .variable(MOUSE_POS_X, input -> ParameterSyntax.write(input.getX()))
            .variable(MOUSE_POS_Y, input -> ParameterSyntax.write(input.getY()))
            .source(after(InputHooks.MOUSE_SCROLL, input -> input))
            .build();

    private InputEvents() {
    }

    static void registerAll() {
        ClientEvents.register(KEY_PRESSED, KEY_RELEASED, CHARACTER_TYPED, MOUSE_MOVED, MOUSE_BUTTON_PRESSED, MOUSE_BUTTON_RELEASED, MOUSE_SCROLLED);
    }

    @NotNull
    private static EventType.Builder<KeyAction> keyBuilder(@NotNull String id, @NotNull InputHook<KeyInputEvent> hook) {
        return ClientEvents.<KeyAction>builder(id, Category.INPUT, Availability.EVERYWHERE)
                .variable(KEY_ID, action -> KeyInput.isKnown(action.key()) ? action.key().getName() : "")
                .variable(KEY_NAME, KeyAction::displayName)
                .variable(KEY_KEYCODE, action -> ParameterSyntax.write(action.input().getKeycode()))
                .variable(KEY_SCANCODE, action -> ParameterSyntax.write(action.input().getKey()))
                .variable(KEY_MODIFIERS, action -> ParameterSyntax.write(action.input().getModifiers()))
                .source(after(hook, KeyAction::of));
    }

    @NotNull
    private static EventType.Builder<MouseButtonInputEvent> mouseButtonBuilder(@NotNull String id, @NotNull InputHook<MouseButtonInputEvent> hook) {
        return ClientEvents.<MouseButtonInputEvent>builder(id, Category.INPUT, Availability.EVERYWHERE)
                .variable(BUTTON, input -> getButtonName(input.getButton()))
                .variable(MOUSE_POS_X, input -> ParameterSyntax.write(input.getX()))
                .variable(MOUSE_POS_Y, input -> ParameterSyntax.write(input.getY()))
                .source(after(hook, input -> input));
    }

    /**
     * Waits until the game handled the input, because listeners can do everything then, like opening another screen.
     *
     * @param data Returns NULL for input that is no event.
     */
    @NotNull
    private static <E extends InputEvent, T> EventType.Source<T> after(@NotNull InputHook<E> hook, @NotNull Function<E, T> data) {
        return event -> hook.after(input -> {
            T created = data.apply(input);
            if (created != null) event.fire(created);
        })::remove;
    }

    /**
     * For input that means nothing without a screen. In worlds, the game also gets the movement of the mouse, but only to turn the camera.
     */
    @Nullable
    private static <E extends InputEvent> E onlyInScreens(@NotNull E input) {
        return input.reachedScreen() ? input : null;
    }

    @NotNull
    private static String getButtonName(int button) {
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> "left";
            case InputConstants.MOUSE_BUTTON_RIGHT -> "right";
            case InputConstants.MOUSE_BUTTON_MIDDLE -> "middle";
            default -> ParameterSyntax.write(button);
        };
    }

    /**
     * A key that got pressed or released.
     *
     * @param input Everything about the input, like the held modifiers and the screen that was open.
     * @param key The position on the keyboard. Best for comparing and saving keys, with its {@link InputConstants.Key#getName()}.
     * @param displayName The name that the controls menu shows, in the language and keyboard layout of the player. Empty for keys that Minecraft doesn't know.
     */
    public record KeyAction(@NotNull KeyInputEvent input, @NotNull InputConstants.Key key, @NotNull String displayName) {

        // Variables can get read in every thread, but the system only tells the name of a key in the main thread, so it has to get asked right away
        @NotNull
        private static KeyAction of(@NotNull KeyInputEvent input) {
            InputConstants.Key key = InputConstants.getKey(input.getEvent());
            return new KeyAction(input, key, KeyInput.isKnown(key) ? KeyInput.getName(key.getValue()).getString() : "");
        }

    }

}
