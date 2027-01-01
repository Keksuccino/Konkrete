package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.PlayerStructures;
import de.keksuccino.persephone.level.StructurePrecision;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PlaceEventsTest {

    private static final Identifier VILLAGE = Identifier.withDefaultNamespace("village_plains");

    private final List<String> log = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();

    @BeforeAll
    static void prepareRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanUp() {
        this.listeners.forEach(EventType.Listener::remove);
        FakeLocalPlayer.leave();
    }

    @AfterAll
    static void closeGame() {
        FakeLocalPlayer.closeGame();
    }

    /** Logs the value of a variable every time the event happens. */
    private void logVariable(EventType<?> event, String variable) {
        this.listeners.add(EventTrigger.of(event).listen(context -> this.log.add(event.getIdentifier() + " " + context.getVariables().get(variable))));
    }

    private void assertLog(String... entries) {
        assertEquals(List.of(entries), this.log);
        this.log.clear();
    }

    private static Holder<Biome> createBiome(boolean precipitation, float temperature) {
        BiomeSpecialEffects effects = new BiomeSpecialEffects.Builder().waterColor(0).build();
        return Holder.direct(new Biome.BiomeBuilder().hasPrecipitation(precipitation).temperature(temperature).downfall(0.5F).specialEffects(effects).generationSettings(BiomeGenerationSettings.EMPTY).build());
    }

    // ---------------------------------------- Biomes ----------------------------------------

    /** Otherwise, something that stops when leaving one biome would stop what just started for the next one. */
    @Test
    void oldBiomeIsLeftBeforeTheNextOneIsEntered() {
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        this.logVariable(PlaceEvents.BIOME_ENTERED, "biome_key");
        this.logVariable(PlaceEvents.BIOME_LEFT, "biome_key");
        FakeLocalPlayer.endTick();
        this.assertLog();

        player.setBiome(Biomes.DESERT);
        FakeLocalPlayer.endTick();
        FakeLocalPlayer.endTick();
        this.assertLog("biome_left minecraft:plains", "biome_entered minecraft:desert");
    }

    @Test
    void firstBiomeOfAWorldIsOnlyEntered() {
        this.logVariable(PlaceEvents.BIOME_LEFT, "biome_key");
        this.logVariable(PlaceEvents.BIOME_ENTERED, "biome_key");
        FakeLocalPlayer.leave();
        FakeLocalPlayer.endTick();

        FakeLocalPlayer.join(Biomes.PLAINS);
        FakeLocalPlayer.endTick();
        this.assertLog("biome_entered minecraft:plains");

        FakeLocalPlayer.leave();
        FakeLocalPlayer.endTick();
        FakeLocalPlayer.join(Biomes.PLAINS);
        FakeLocalPlayer.endTick();
        this.assertLog("biome_entered minecraft:plains");
    }

    @Test
    void biomesOfMissingChunksDontCount() {
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.DESERT);
        this.logVariable(PlaceEvents.BIOME_ENTERED, "biome_key");
        FakeLocalPlayer.endTick();

        player.chunkLoaded = false;
        player.setBiome(Biomes.PLAINS);
        FakeLocalPlayer.endTick();
        player.chunkLoaded = true;
        player.setBiome(Biomes.DESERT);
        FakeLocalPlayer.endTick();
        this.assertLog();
    }

    @Test
    void nothingIsEnteredAfterAListenerLeftTheWorld() {
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        this.listeners.add(PlaceEvents.BIOME_LEFT.listen(biome -> FakeLocalPlayer.leave()));
        this.logVariable(PlaceEvents.BIOME_ENTERED, "biome_key");
        FakeLocalPlayer.endTick();

        player.setBiome(Biomes.DESERT);
        FakeLocalPlayer.endTick();
        this.assertLog();
    }

    // ---------------------------------------- Dimensions ----------------------------------------

    @Test
    void dimensionIsEnteredWhenItFinishedLoading() {
        this.logVariable(PlaceEvents.DIMENSION_ENTERED, "dimension_key");
        this.logVariable(PlaceEvents.DIMENSION_ENTERED, "previous_dimension_key");
        FakeLocalPlayer.leave();
        FakeLocalPlayer.endTick();
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        FakeLocalPlayer.endTick();
        this.assertLog("dimension_entered minecraft:overworld", "dimension_entered ");

        player.loaded = false;
        player.dimension = Level.NETHER;
        FakeLocalPlayer.endTick();
        this.assertLog();
        player.loaded = true;
        FakeLocalPlayer.endTick();
        this.assertLog("dimension_entered minecraft:the_nether", "dimension_entered minecraft:overworld");

        // Respawning
        player.loaded = false;
        FakeLocalPlayer.endTick();
        player.loaded = true;
        FakeLocalPlayer.endTick();
        this.assertLog();
    }

    // ---------------------------------------- Weather ----------------------------------------

    @ParameterizedTest
    @CsvSource({
            "false, false, true, 0.8, clear, false, false",
            "true, false, true, 0.8, rain, true, false",
            "true, false, true, 0.0, rain, false, true",
            "true, false, false, 2.0, rain, false, false",
            "true, true, true, 0.8, thunder, true, false",
            "true, true, false, 2.0, thunder, false, false"
    })
    void weatherDependsOnThePlace(boolean raining, boolean thundering, boolean precipitation, float temperature, String type, String canRain, String canSnow) {
        this.logVariable(PlaceEvents.WEATHER_CHANGED, "weather_type");
        this.logVariable(PlaceEvents.WEATHER_CHANGED, "weather_can_rain");
        this.logVariable(PlaceEvents.WEATHER_CHANGED, "weather_can_snow");
        FakeLocalPlayer.leave();
        FakeLocalPlayer.endTick();
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        player.biome = createBiome(precipitation, temperature);
        player.raining = raining;
        player.thundering = thundering;

        FakeLocalPlayer.endTick();
        this.assertLog("weather_changed " + type, "weather_changed " + canRain, "weather_changed " + canSnow);
    }

    @Test
    void walkingIntoADesertOnlyChangesTheWeatherWhileItRains() {
        Holder<Biome> forest = createBiome(true, 0.8F);
        Holder<Biome> desert = createBiome(false, 2.0F);
        List<PlaceEvents.Weather> weathers = new ArrayList<>();
        FakeLocalPlayer player = FakeLocalPlayer.join(Biomes.PLAINS);
        player.biome = forest;
        this.listeners.add(PlaceEvents.WEATHER_CHANGED.listen(weathers::add));
        FakeLocalPlayer.endTick();
        player.biome = desert;
        FakeLocalPlayer.endTick();
        player.biome = forest;
        FakeLocalPlayer.endTick();
        assertEquals(List.of(), weathers);

        player.raining = true;
        FakeLocalPlayer.endTick();
        player.biome = desert;
        FakeLocalPlayer.endTick();
        player.raining = false;
        FakeLocalPlayer.endTick();
        assertEquals(List.of(new PlaceEvents.Weather(PlaceEvents.WeatherType.RAIN, Biome.Precipitation.RAIN), new PlaceEvents.Weather(PlaceEvents.WeatherType.RAIN, Biome.Precipitation.NONE), new PlaceEvents.Weather(PlaceEvents.WeatherType.CLEAR, Biome.Precipitation.NONE)), weathers);
    }

    // ---------------------------------------- Structures ----------------------------------------

    /** The server searches for structures as long as the hooks have listeners. */
    @Test
    void serverOnlySearchesWhileSomeoneListens() {
        PlayerStructures chunk = PlayerStructures.of(StructurePrecision.CHUNK);
        PlayerStructures piece = PlayerStructures.of(StructurePrecision.PIECE);
        FakeLocalPlayer.join(Biomes.PLAINS);

        EventType.Listener entered = PlaceEvents.STRUCTURE_ENTERED.listen(structure -> {});
        EventType.Listener left = PlaceEvents.STRUCTURE_LEFT.listen(structure -> {});
        assertTrue(chunk.entered().hasListeners() && chunk.left().hasListeners());
        assertFalse(piece.entered().hasListeners() || piece.left().hasListeners());
        entered.remove();
        left.remove();
        assertFalse(chunk.entered().hasListeners() || chunk.left().hasListeners());

        EventType.Listener interiorEntered = PlaceEvents.STRUCTURE_INTERIOR_ENTERED.listen(structure -> {});
        EventType.Listener interiorLeft = PlaceEvents.STRUCTURE_INTERIOR_LEFT.listen(structure -> {});
        assertTrue(piece.entered().hasListeners() && piece.left().hasListeners());
        assertFalse(chunk.entered().hasListeners() || chunk.left().hasListeners());
        interiorEntered.remove();
        interiorLeft.remove();
        assertFalse(piece.entered().hasListeners() || piece.left().hasListeners());
    }

    @Test
    void structuresThatThePlayerAlreadyIsInDontCount() {
        PlayerStructures structures = PlayerStructures.of(StructurePrecision.CHUNK);
        FakeLocalPlayer.join(Biomes.PLAINS);
        this.logVariable(PlaceEvents.STRUCTURE_ENTERED, "structure_key");
        this.logVariable(PlaceEvents.STRUCTURE_LEFT, "structure_key");
        FakeLocalPlayer.endTick();
        structures.entered().run(VILLAGE);
        this.assertLog();
        structures.left().run(VILLAGE);
        this.assertLog("structure_left minecraft:village_plains");

        // In the next world, the first ones count too
        FakeLocalPlayer.join(Biomes.PLAINS);
        FakeLocalPlayer.endTick();
        structures.entered().run(VILLAGE);
        this.assertLog("structure_entered minecraft:village_plains");
    }

}
