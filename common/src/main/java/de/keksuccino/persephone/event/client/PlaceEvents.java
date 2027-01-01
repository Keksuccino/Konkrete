package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.BiomeUtils;
import de.keksuccino.persephone.level.LevelNames;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.level.PlayerStructures;
import de.keksuccino.persephone.level.StructurePrecision;
import de.keksuccino.persephone.level.WeatherUtils;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Events about where the player is, and about the weather there.
 *
 * <p>After joining a world, respawning or changing the dimension, biomes, dimensions and the weather wait until the world finished loading, so the loading screen is already gone when these events happen.</p>
 *
 * <p>Only the server knows where structures are, so the events about them only happen in singleplayer and on servers that have Persephone. The server has to search for them as long as there are listeners, so remove these when nobody needs
 * them anymore. {@link PlayerStructures} has more about that.</p>
 */
public final class PlaceEvents {

    private static final Parameter BIOME_KEY = SharedVariables.builder("biome_key", ParameterType.TEXT).example("minecraft:desert").build();
    private static final Parameter BIOME_NAME = SharedVariables.builder("biome_name", ParameterType.TEXT).example("Desert").build();
    private static final Parameter DIMENSION_NAME = Parameter.builder("dimension_name", ParameterType.TEXT).example("The Nether").build();
    private static final Parameter PREVIOUS_DIMENSION_KEY = Parameter.builder("previous_dimension_key", ParameterType.TEXT).example("minecraft:overworld").optional().build();
    private static final Parameter WEATHER_TYPE = Parameter.builder("weather_type", ParameterType.CHOICE).options(Arrays.stream(WeatherType.values()).map(ParameterSyntax::write).toArray(String[]::new)).build();
    private static final Parameter STRUCTURE_KEY = SharedVariables.builder("structure_key", ParameterType.TEXT).example("minecraft:village_plains").build();

    // Has to be above the events that use it
    private static final SharedSource BIOMES = new SharedSource(PlaceEvents::startBiomeTracking);

    /** The player got into another biome. Also happens for the first one after joining a world. */
    public static final EventType<ResourceKey<Biome>> BIOME_ENTERED = biomeBuilder("biome_entered").legacyIdentifiers("enter_biome").build();

    /** The player left a biome, right before {@link #BIOME_ENTERED} happens for the next one. Leaving the world doesn't count. */
    public static final EventType<ResourceKey<Biome>> BIOME_LEFT = biomeBuilder("biome_left").legacyIdentifiers("leave_biome").build();

    /** The player got into another dimension. Also happens for the first one after joining a world, but not for respawning in the same one. */
    public static final EventType<DimensionChange> DIMENSION_ENTERED = ClientEvents.<DimensionChange>builder("dimension_entered", Category.WORLD, Availability.WORLD)
            .variable(SharedVariables.DIMENSION_KEY, change -> change.dimension().identifier().toString())
            .variable(DIMENSION_NAME, change -> LevelNames.getDimensionName(change.dimension()).getString())
            .variable(PREVIOUS_DIMENSION_KEY, change -> (change.previous() != null) ? change.previous().identifier().toString() : "")
            .source(PlayerState.changed(player -> isLoaded(player) ? player.level().dimension() : null, (player, previous, current) -> new DimensionChange(current, previous)))
            .legacyIdentifiers("enter_dimension")
            .build();

    /**
     * The weather at the place of the player changed, or the player got to a place with other weather. For example, walking from a rainy forest into a desert counts, because there is no rain in deserts. Roofs don't matter, so going into a
     * house changes nothing. Also happens once after joining a world, no matter how the weather is.
     */
    public static final EventType<Weather> WEATHER_CHANGED = ClientEvents.<Weather>builder("weather_changed", Category.WORLD, Availability.WORLD)
            .variable(WEATHER_TYPE, weather -> ParameterSyntax.write(weather.type()))
            .variable("weather_can_snow", ParameterType.BOOLEAN, weather -> Boolean.toString(weather.precipitation() == Biome.Precipitation.SNOW))
            .variable("weather_can_rain", ParameterType.BOOLEAN, weather -> Boolean.toString(weather.precipitation() == Biome.Precipitation.RAIN))
            .source(PlayerState.changed(PlaceEvents::findWeather, (player, previous, current) -> current))
            .build();

    /**
     * The player got into a chunk that a structure goes through, no matter at which height. So this also happens above or close to structures, like a mineshaft under the surface. Also happens for the structures around the player after
     * joining a world. If there is more than one structure, this happens for each of them.
     *
     * @see StructurePrecision#CHUNK
     */
    public static final EventType<Identifier> STRUCTURE_ENTERED = structureBuilder("structure_entered").source(structureEnteredSource(StructurePrecision.CHUNK)).legacyIdentifiers("enter_structure").build();

    /** The player left all chunks of a structure. Happens about two seconds later, so walking along the border doesn't count as leaving it all the time. Leaving the world doesn't count. */
    public static final EventType<Identifier> STRUCTURE_LEFT = structureBuilder("structure_left").source(structureLeftSource(StructurePrecision.CHUNK)).legacyIdentifiers("leave_structure").build();

    /**
     * The player got into one of the parts of a structure, like a house of a village or a room of a stronghold. Also happens if they already are in there after joining a world. Going from one part right into another one of the same
     * structure changes nothing.
     *
     * @see StructurePrecision#PIECE
     */
    public static final EventType<Identifier> STRUCTURE_INTERIOR_ENTERED = structureBuilder("structure_interior_entered").source(structureEnteredSource(StructurePrecision.PIECE)).legacyIdentifiers("enter_structure_high_precision").build();

    /** The player left all parts of a structure. Happens about one second later, so quickly going from one house to the next one doesn't count as leaving it. Leaving the world doesn't count. */
    public static final EventType<Identifier> STRUCTURE_INTERIOR_LEFT = structureBuilder("structure_interior_left").source(structureLeftSource(StructurePrecision.PIECE)).legacyIdentifiers("leave_structure_high_precision").build();

    private PlaceEvents() {
    }

    static void registerAll() {
        ClientEvents.register(BIOME_ENTERED, BIOME_LEFT, DIMENSION_ENTERED, WEATHER_CHANGED, STRUCTURE_ENTERED, STRUCTURE_LEFT, STRUCTURE_INTERIOR_ENTERED, STRUCTURE_INTERIOR_LEFT);
    }

    // ---------------------------------------- Biomes ----------------------------------------

    @NotNull
    private static EventType.Builder<ResourceKey<Biome>> biomeBuilder(@NotNull String id) {
        return ClientEvents.<ResourceKey<Biome>>builder(id, Category.WORLD, Availability.WORLD)
                .variable(BIOME_KEY, biome -> biome.identifier().toString())
                .variable(BIOME_NAME, biome -> LevelNames.getBiomeName(biome).getString())
                .source(BIOMES.forEvent());
    }

    @NotNull
    private static Runnable startBiomeTracking() {
        ChangeDetector<ResourceKey<Biome>> detector = new ChangeDetector<>();
        return ClientHooks.TICK_END.register(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            Object session = LevelTopicClient.getSession();
            ChangeDetector.Change<ResourceKey<Biome>> change = detector.update(session, (player != null) ? findBiome(player) : null);
            if (change == null) return;
            if (change.previous() != null) BIOME_LEFT.fire(change.previous());
            // Its listeners can do everything, also leave the world
            if (LevelTopicClient.getSession() == session) BIOME_ENTERED.fire(change.current());
        })::remove;
    }

    /**
     * @return NULL if nobody knows it, which is also the case for biomes without an ID. These only exist if a mod creates them while the game runs.
     */
    @Nullable
    private static ResourceKey<Biome> findBiome(@NotNull LocalPlayer player) {
        Holder<Biome> biome = isLoaded(player) ? BiomeUtils.getBiome(player.level(), player.blockPosition()) : null;
        return (biome != null) ? biome.unwrapKey().orElse(null) : null;
    }

    /**
     * @return NULL if nobody knows it yet, because it depends on the biome.
     */
    @Nullable
    private static Weather findWeather(@NotNull LocalPlayer player) {
        boolean known = isLoaded(player) && (BiomeUtils.getBiome(player.level(), player.blockPosition()) != null);
        return known ? Weather.at(player.level(), player.blockPosition()) : null;
    }

    // ---------------------------------------- Structures ----------------------------------------

    @NotNull
    private static EventType.Builder<Identifier> structureBuilder(@NotNull String id) {
        return ClientEvents.<Identifier>builder(id, Category.WORLD, Availability.WORLD).variable(STRUCTURE_KEY, Identifier::toString);
    }

    @NotNull
    private static EventType.Source<Identifier> structureEnteredSource(@NotNull StructurePrecision precision) {
        return FirstAnswerFilter.createSource(() -> PlayerStructures.of(precision).entered(), () -> PlayerStructures.of(precision).isKnown(), structure -> structure);
    }

    /**
     * Needs no {@link FirstAnswerFilter}, because the first answer of the server only has structures that the player is in.
     */
    @NotNull
    private static EventType.Source<Identifier> structureLeftSource(@NotNull StructurePrecision precision) {
        return event -> PlayerStructures.of(precision).left().register(event::fire)::remove;
    }

    // ---------------------------------------- Loading ----------------------------------------

    /**
     * After joining, respawning and changing the dimension, the server needs a moment to send where the player is and how the weather is. Until then, nothing about the place is certain.
     */
    private static boolean isLoaded(@NotNull LocalPlayer player) {
        return player.connection.hasClientLoaded();
    }

    // ---------------------------------------- Data ----------------------------------------

    /**
     * @param previous NULL if it's the first dimension after joining a world.
     */
    public record DimensionChange(@NotNull ResourceKey<Level> dimension, @Nullable ResourceKey<Level> previous) {
    }

    /**
     * The weather at one place.
     *
     * @param type The weather of the whole dimension, so it can also be {@link WeatherType#RAIN} in a desert.
     * @param precipitation What falls from the sky at the place. Depends on the biome and the height, see {@link WeatherUtils#getPrecipitation}.
     */
    public record Weather(@NotNull WeatherType type, @NotNull Biome.Precipitation precipitation) {

        @NotNull
        static Weather at(@NotNull Level level, @NotNull BlockPos pos) {
            // There is no thunder without rain
            WeatherType type = level.isThundering() ? WeatherType.THUNDER : (level.isRaining() ? WeatherType.RAIN : WeatherType.CLEAR);
            return new Weather(type, WeatherUtils.getPrecipitation(level, pos));
        }

    }

    /**
     * The weather of a whole dimension. Dimensions without weather, like the Nether, always have {@link #CLEAR}.
     */
    public enum WeatherType {

        CLEAR,
        /** Rain or snow, depending on the place. */
        RAIN,
        THUNDER

    }

}
