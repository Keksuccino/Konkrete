package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.input.KeyInput;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import org.jetbrains.annotations.NotNull;

/**
 * Conditions about the mouse and the keyboard. Only for the client.
 */
final class InputConditions {

    static final Parameter KEY = Parameter.builder("key", ParameterType.LOOKUP).lookup(ParameterLookups.KEYS).validator(InputConditions::looksLikeKeyName).defaultValue("key.keyboard.g").build();
    private static final Parameter BUTTON = Parameter.builder("button", ParameterType.CHOICE).options("left", "right", "middle").defaultValue("left").build();

    private InputConditions() {
    }

    static void registerAll() {
        BuiltInCondition.register(BuiltInCondition.builder("is_key_pressed", Category.INPUT, Availability.EVERYWHERE, (values, context) -> KeyInput.isDown(values.getString(KEY).strip())).parameter(KEY).clientOnly().build());
        BuiltInCondition.register(BuiltInCondition.builder("is_mouse_button_pressed", Category.INPUT, Availability.EVERYWHERE, (values, context) -> isMouseButtonDown(values)).parameter(BUTTON).clientOnly().legacyIdentifiers("mouse_click").build());
    }

    /**
     * Only for the warnings of editors, and mostly for numbers. They never work, because the same number is another key in other versions of Minecraft. Doesn't check if the key exists, like for all other lookups.
     */
    private static boolean looksLikeKeyName(@NotNull String value) {
        String name = value.strip();
        return name.startsWith("key.keyboard.") || name.startsWith("key.mouse.");
    }

    /**
     * @return Always false for values that are no option. Only a missing value gets replaced with the default one.
     */
    static boolean isMouseButtonDown(@NotNull ParameterValues values) {
        String button = values.getValidChoice(BUTTON);
        if (button == null) return false;
        return switch (button) {
            case "left" -> MouseInput.isLeftDown();
            case "right" -> MouseInput.isRightDown();
            default -> MouseInput.isMiddleDown();
        };
    }

}
