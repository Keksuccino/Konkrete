package de.keksuccino.persephone.placeholder.placeholders.nbt;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import org.jetbrains.annotations.NotNull;

/**
 * The parameters of both NBT placeholders, which share their texts too.
 */
final class NbtParameters {

    static final String ENTITY = "entity";
    static final String BLOCK = "block";
    static final String STORAGE = "storage";

    private static final String SOURCE_NAME = "source_type";

    /** Clients only know entities and blocks. */
    static final Parameter CLIENT_SOURCE = builder(SOURCE_NAME, ParameterType.CHOICE).options(ENTITY, BLOCK).defaultValue(ENTITY).build();
    static final Parameter SERVER_SOURCE = CLIENT_SOURCE.toBuilder().options(STORAGE).build();
    static final Parameter ENTITY_SELECTOR = builder("entity_selector", ParameterType.ENTITY_SELECTOR).defaultValue("@s").onlyWhen(SOURCE_NAME, ENTITY).build();
    static final Parameter BLOCK_POSITION = builder("block_pos", ParameterType.BLOCK_POS).relativeCoordinates().defaultValue("").example("~ ~-1 ~").onlyWhen(SOURCE_NAME, BLOCK).build();
    static final Parameter STORAGE_ID = builder("storage_id", ParameterType.LOOKUP).lookup(ParameterLookups.NBT_STORAGES).defaultValue("").example("mypack:points").onlyWhen(SOURCE_NAME, STORAGE).build();
    static final Parameter PATH = builder("nbt_path", ParameterType.NBT_PATH).defaultValue("foodLevel").build();
    /** Empty means everything there is, which clients don't support. */
    static final Parameter SERVER_PATH = PATH.toBuilder().optional().build();
    static final Parameter RETURN_TYPE = builder("return_type", ParameterType.CHOICE).options("value", "string", "snbt", "json").defaultValue("value").optional().build();
    /** Clients also scale the numbers in the JSON format. */
    static final Parameter CLIENT_SCALE = scale("value", "json");
    static final Parameter SERVER_SCALE = scale("value");

    private NbtParameters() {
    }

    @NotNull
    private static Parameter scale(@NotNull String... returnTypes) {
        return builder("scale", ParameterType.DECIMAL).defaultValue("1.0").optional().onlyWhen("return_type", returnTypes).build();
    }

    @NotNull
    private static Parameter.Builder builder(@NotNull String name, @NotNull ParameterType type) {
        return Parameter.builder(name, type).localizationKey("persephone.placeholders.params.nbt." + name);
    }

}
