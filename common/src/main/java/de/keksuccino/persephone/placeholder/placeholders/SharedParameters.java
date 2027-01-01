package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.parameter.NumberUnit;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.system.TimeZones;
import de.keksuccino.persephone.text.TextKind;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Parameters that more than one of Persephone's own placeholders has. They also share their texts, so these only exist once in the language files.
 */
@ApiStatus.Internal
public final class SharedParameters {

    /** The number of a slot in the inventory of the player, including armor, off-hand and the equipment of mounts. */
    public static final Parameter SLOT = builder("slot", ParameterType.INTEGER).range(0, 42).defaultValue("0").build();
    /** The address of a server that doesn't have to be the current one. */
    public static final Parameter SERVER = builder("ip", ParameterType.SERVER_ADDRESS).example("mc.example.com:25565").build();
    public static final Parameter TIME_ZONE = builder("timezone", ParameterType.LOOKUP).lookup(ParameterLookups.TIME_ZONES).defaultValue(ParameterLookups.SYSTEM_TIME_ZONE).validator(TimeZones::exists).example("Europe/Berlin").optional().build();
    public static final Parameter TWELVE_HOUR_FORMAT = flag("twelve_hour_format", false);
    /** Returns text components as JSON instead of text with formatting codes. */
    public static final Parameter AS_JSON = flag("as_json", false);
    public static final Parameter BOSS_INDEX = builder("boss_index", ParameterType.INTEGER).min(0).defaultValue("0").build();
    /** Stands between the entries of a list. */
    public static final Parameter SEPARATOR = builder("separator", ParameterType.TEXT).defaultValue(", ").optional().build();

    private SharedParameters() {
    }

    /**
     * The text that a placeholder converts or measures.
     */
    @NotNull
    public static Parameter text(@NotNull String defaultValue) {
        return textBuilder(defaultValue).build();
    }

    @NotNull
    public static Parameter.Builder textBuilder(@NotNull String defaultValue) {
        return builder("text", ParameterType.TEXT).textKind(TextKind.FORMATTING_CODES).multiLine().defaultValue(defaultValue);
    }

    /**
     * The number that a placeholder calculates with.
     */
    @NotNull
    public static Parameter number(@NotNull String defaultValue) {
        return builder("num", ParameterType.DECIMAL).defaultValue(defaultValue).build();
    }

    @NotNull
    public static Parameter angle(@NotNull String defaultValue) {
        return builder("angle", ParameterType.DECIMAL).unit(NumberUnit.RADIANS).defaultValue(defaultValue).build();
    }

    /**
     * If something should be the key, like {@code minecraft:forest}, instead of the localized name.
     */
    @NotNull
    public static Parameter asKey(boolean defaultValue) {
        return flag("as_key", defaultValue);
    }

    @NotNull
    private static Parameter flag(@NotNull String name, boolean defaultValue) {
        return builder(name, ParameterType.BOOLEAN).defaultValue(String.valueOf(defaultValue)).optional().build();
    }

    @NotNull
    private static Parameter.Builder builder(@NotNull String name, @NotNull ParameterType type) {
        return Parameter.builder(name, type).localizationKey("persephone.placeholders.params." + name);
    }

}
