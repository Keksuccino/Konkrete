package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.condition.conditions.world.ActiveRaidAreaCondition;
import de.keksuccino.persephone.condition.conditions.world.InTagCondition;
import de.keksuccino.persephone.condition.conditions.world.PlayerInStructureCondition;
import de.keksuccino.persephone.level.BiomeUtils;
import de.keksuccino.persephone.level.EntityUtils;
import de.keksuccino.persephone.level.WeatherUtils;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterLookups;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.function.BiPredicate;

/**
 * Conditions about the world and the place the player is at. They also work on servers, for every player.
 */
final class WorldConditions {

    private static final Parameter DIFFICULTY = Parameter.builder("difficulty", ParameterType.CHOICE).options(Arrays.stream(Difficulty.values()).map(Difficulty::getSerializedName).toArray(String[]::new)).defaultValue(Difficulty.NORMAL.getSerializedName()).build();
    private static final Parameter BIOME = Parameter.builder("biome", ParameterType.LOOKUP).lookup(ParameterLookups.BIOMES).defaultValue("minecraft:plains").build();
    private static final Parameter DIMENSION = Parameter.builder("dimension", ParameterType.LOOKUP).lookup(ParameterLookups.DIMENSIONS).defaultValue("minecraft:overworld").build();
    private static final Parameter ENTITY = Parameter.builder("entity", ParameterType.LOOKUP).lookup(ParameterLookups.ENTITY_TYPES).defaultValue("minecraft:pig").build();
    private static final Parameter RADIUS = Parameter.builder("radius", ParameterType.DECIMAL).range(0.0D, EntityUtils.MAX_RADIUS).defaultValue("10").build();

    private WorldConditions() {
    }

    static void registerAll() {

        // World
        BuiltInCondition.register(BuiltInCondition.builder("is_world_loaded", Category.WORLD, Availability.EVERYWHERE, (values, context) -> context.getLevel() != null).legacyIdentifiers("fancymenu_loading_requirement_is_world_loaded").build());
        BuiltInCondition.register(levelBuilder("is_hardcore", (level, values) -> level.getLevelData().isHardcore()).build());
        BuiltInCondition.register(levelBuilder("is_difficulty", WorldConditions::isDifficulty).parameter(DIFFICULTY).build());
        BuiltInCondition.register(new InTagCondition());

        // Weather
        BuiltInCondition.register(placeBuilder("is_raining", (player, values) -> hasPrecipitation(player, Biome.Precipitation.RAIN)).build());
        BuiltInCondition.register(placeBuilder("is_snowing", (player, values) -> hasPrecipitation(player, Biome.Precipitation.SNOW)).build());
        BuiltInCondition.register(levelBuilder("is_thundering", (level, values) -> level.isThundering()).build());
        // There is no thunder without rain
        BuiltInCondition.register(levelBuilder("is_clear_weather", (level, values) -> !level.isRaining()).build());

        // Place of the player
        BuiltInCondition.register(placeBuilder("is_player_in_biome", WorldConditions::isInBiome).parameter(BIOME).build());
        BuiltInCondition.register(placeBuilder("is_player_in_dimension", (player, values) -> player.level().dimension().identifier().equals(readId(values, DIMENSION))).parameter(DIMENSION).build());
        BuiltInCondition.register(new PlayerInStructureCondition().withLegacyIdentifiers("spiffy_is_player_in_structure"));
        BuiltInCondition.register(new ActiveRaidAreaCondition());
        BuiltInCondition.register(placeBuilder("is_entity_nearby", WorldConditions::isEntityNearby).parameter(ENTITY).parameter(RADIUS).build());

    }

    /**
     * For conditions about the whole world, which don't need a player.
     */
    @NotNull
    private static SimpleCondition.Builder levelBuilder(@NotNull String id, @NotNull BiPredicate<Level, ParameterValues> check) {
        return BuiltInCondition.builder(id, Category.WORLD, Availability.WORLD, (values, context) -> {
            Level level = context.getLevel();
            return (level != null) && check.test(level, values);
        }).mainThreadOnly();
    }

    /**
     * For conditions about the place the player is at. They always use the level of the player, because their position means nothing in other ones.
     */
    @NotNull
    private static SimpleCondition.Builder placeBuilder(@NotNull String id, @NotNull BiPredicate<Player, ParameterValues> check) {
        return BuiltInCondition.playerBuilder(id, check).category(Category.WORLD);
    }

    private static boolean isDifficulty(@NotNull Level level, @NotNull ParameterValues values) {
        return level.getDifficulty().getSerializedName().equals(values.getValidChoice(DIFFICULTY));
    }

    private static boolean hasPrecipitation(@NotNull Player player, @NotNull Biome.Precipitation precipitation) {
        return WeatherUtils.getPrecipitation(player.level(), player.blockPosition()) == precipitation;
    }

    private static boolean isInBiome(@NotNull Player player, @NotNull ParameterValues values) {
        Identifier wantedBiome = readId(values, BIOME);
        Holder<Biome> biome = (wantedBiome != null) ? BiomeUtils.getBiome(player.level(), player.blockPosition()) : null;
        return (biome != null) && biome.is(wantedBiome);
    }

    private static boolean isEntityNearby(@NotNull Player player, @NotNull ParameterValues values) {
        // Not getValue, because that one returns pigs for unknown IDs
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(readId(values, ENTITY)).orElse(null);
        Double radius = values.getValidDouble(RADIUS);
        return (type != null) && (radius != null) && EntityUtils.isNearby(player, type, radius);
    }

    /**
     * @return NULL if the ID isn't valid.
     */
    @Nullable
    private static Identifier readId(@NotNull ParameterValues values, @NotNull Parameter parameter) {
        return Identifier.tryParse(values.getString(parameter).strip());
    }

}
