package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;

/**
 * Variables that events of more than one class have, and everything that helps to create variables.
 */
final class SharedVariables {

    static final Parameter BLOCK_KEY = builder("block_key", ParameterType.TEXT).example("minecraft:stone").build();
    static final Parameter BLOCK_POS_X = builder("block_pos_x", ParameterType.INTEGER).example("120").build();
    static final Parameter BLOCK_POS_Y = builder("block_pos_y", ParameterType.INTEGER).example("64").build();
    static final Parameter BLOCK_POS_Z = builder("block_pos_z", ParameterType.INTEGER).example("-35").build();
    static final Parameter ENTITY_KEY = builder("entity_key", ParameterType.TEXT).example("minecraft:pig").build();
    static final Parameter ENTITY_UUID = builder("entity_uuid", ParameterType.TEXT).example("069a79f4-44e9-4726-a5be-fca90e38aaf5").build();
    static final Parameter ENTITY_POS_X = builder("entity_pos_x", ParameterType.DECIMAL).example("120.5").build();
    static final Parameter ENTITY_POS_Y = builder("entity_pos_y", ParameterType.DECIMAL).example("64").build();
    static final Parameter ENTITY_POS_Z = builder("entity_pos_z", ParameterType.DECIMAL).example("-34.5").build();
    static final Parameter DEATH_POS_X = builder("death_pos_x", ParameterType.DECIMAL).example("120.5").build();
    static final Parameter DEATH_POS_Y = builder("death_pos_y", ParameterType.DECIMAL).example("64").build();
    static final Parameter DEATH_POS_Z = builder("death_pos_z", ParameterType.DECIMAL).example("-34.5").build();
    /** In blocks. */
    static final Parameter DISTANCE_TO_PLAYER = builder("distance_to_player", ParameterType.DECIMAL).example("4.5").build();
    static final Parameter DIMENSION_KEY = builder("dimension_key", ParameterType.TEXT).example("minecraft:the_nether").build();
    static final Parameter ITEM_KEY = builder("item_key", ParameterType.TEXT).example("minecraft:diamond_pickaxe").build();
    static final Parameter PLAYER_NAME = builder("player_name", ParameterType.TEXT).example("Steve").build();
    static final Parameter PLAYER_UUID = builder("player_uuid", ParameterType.TEXT).example("069a79f4-44e9-4726-a5be-fca90e38aaf5").build();

    private SharedVariables() {
    }

    /**
     * Starts a variable that more than one event has. They all share its description, so it only exists once in the language files.
     */
    @NotNull
    static Parameter.Builder builder(@NotNull String name, @NotNull ParameterType type) {
        return Parameter.builder(name, type).localizationKey("persephone.events.variables." + name);
    }

    // ---------------------------------------- Values ----------------------------------------

    // All of them write the complete ID, like "minecraft:stone"

    @NotNull
    static String writeKey(@NotNull Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    @NotNull
    static String writeKey(@NotNull Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    @NotNull
    static String writeKey(@NotNull EntityType<?> type) {
        return EntityType.getKey(type).toString();
    }

}
