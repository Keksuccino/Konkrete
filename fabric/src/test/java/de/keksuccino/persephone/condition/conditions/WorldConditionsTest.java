package de.keksuccino.persephone.condition.conditions;

import com.mojang.serialization.Lifecycle;
import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.ConditionInstance;
import de.keksuccino.persephone.condition.ConditionResult;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.testing.TestLevel;
import de.keksuccino.persephone.threading.MainThread;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidStructure;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the conditions for a player of a dedicated server.
 */
class WorldConditionsTest {

    private TestLevel level;
    private TestLevel.TestPlayer player;

    @BeforeAll
    static void registerConditions() {
        BuiltInConditions.register();
    }

    @BeforeEach
    void createWorld() {
        this.setOnServerThread(true);
        this.level = TestLevel.create();
        this.player = this.level.addPlayer(new Vec3(0.5D, 64.0D, 0.5D));
    }

    @AfterEach
    void resetSide() {
        MainThread.setSide(null);
    }

    private void setOnServerThread(boolean onServerThread) {
        MainThread.setSide(new MainThread.Side(false, () -> onServerThread));
    }

    private boolean isMet(String id, String... values) {
        return ConditionInstance.of(id, values).isMet(ConditionContext.of(this.player));
    }

    private static Holder<Biome> createBiome(boolean precipitation, float temperature) {
        BiomeSpecialEffects effects = new BiomeSpecialEffects.Builder().waterColor(0).build();
        return Holder.direct(new Biome.BiomeBuilder().hasPrecipitation(precipitation).temperature(temperature).downfall(0.5F).specialEffects(effects).generationSettings(BiomeGenerationSettings.EMPTY).build());
    }

    // ---------------------------------------- World ----------------------------------------

    @Test
    void conditionsAboutTheWorldNeedNoPlayer() {
        ConditionContext onlyLevel = ConditionContext.builder().level(this.level).build();
        this.level.hardcore = true;
        this.level.raining = true;
        this.level.thundering = true;

        for (String id : List.of("is_world_loaded", "is_hardcore", "is_difficulty", "is_thundering")) {
            assertTrue(ConditionInstance.of(id).isMet(onlyLevel), id);
            assertFalse(ConditionInstance.of(id).isMet(), id);
        }
        assertFalse(ConditionInstance.of("is_clear_weather").isMet(onlyLevel));
        for (String id : List.of("is_raining", "is_snowing", "is_player_in_biome", "is_player_in_dimension", "is_entity_nearby", "is_player_in_structure", "is_in_active_raid_area")) {
            assertFalse(ConditionInstance.of(id).isMet(onlyLevel), id);
        }
    }

    @Test
    void difficultiesCanBeWrittenInDifferentWays() {
        this.level.difficulty = Difficulty.HARD;

        assertTrue(this.isMet("is_difficulty", "difficulty", "hard"));
        assertTrue(this.isMet("is_difficulty", "difficulty", " Hard "));
        assertFalse(this.isMet("is_difficulty", "difficulty", "normal"));
        // Must not silently become the default value
        this.level.difficulty = Difficulty.NORMAL;
        assertTrue(this.isMet("is_difficulty"));
        assertFalse(this.isMet("is_difficulty", "difficulty", "nonsense"));
        assertFalse(this.isMet("is_difficulty", "difficulty", ""));
    }

    // ---------------------------------------- Weather ----------------------------------------

    @ParameterizedTest
    @CsvSource({"true, 0.8, true, false", "true, 0.0, false, true", "false, 2.0, false, false"})
    void rainAndSnowDependOnTheBiome(boolean precipitation, float temperature, boolean rain, boolean snow) {
        this.level.biome = createBiome(precipitation, temperature);

        assertFalse(this.isMet("is_raining"));
        assertFalse(this.isMet("is_snowing"));
        assertTrue(this.isMet("is_clear_weather"));

        this.level.raining = true;
        assertEquals(rain, this.isMet("is_raining"));
        assertEquals(snow, this.isMet("is_snowing"));
        assertFalse(this.isMet("is_clear_weather"));
    }

    // ---------------------------------------- Place ----------------------------------------

    @Test
    void biomesAndDimensionsGetComparedByTheirId() {
        this.level.biome = Holder.Reference.createStandAlone(new HolderOwner<>() {}, Biomes.DESERT);
        this.level.dimension = Level.NETHER;

        for (String biome : List.of("minecraft:desert", "desert", " desert ")) assertTrue(this.isMet("is_player_in_biome", "biome", biome), biome);
        for (String biome : List.of("minecraft:plains", "mymod:desert", "Desert", "", "not an id")) assertFalse(this.isMet("is_player_in_biome", "biome", biome), biome);
        for (String dimension : List.of("minecraft:the_nether", "the_nether", " the_nether ")) assertTrue(this.isMet("is_player_in_dimension", "dimension", dimension), dimension);
        for (String dimension : List.of("minecraft:overworld", "mymod:the_nether", "", "not an id")) assertFalse(this.isMet("is_player_in_dimension", "dimension", dimension), dimension);
    }

    /** The game has a placeholder biome with rain for these. */
    @Test
    void biomesOfMissingChunksAreUnknown() {
        this.level.raining = true;
        this.level.biome = createBiome(true, 0.8F);
        this.level.loaded = false;
        assertFalse(this.isMet("is_raining"));

        this.level.biome = Holder.Reference.createStandAlone(new HolderOwner<>() {}, Biomes.PLAINS);
        assertFalse(this.isMet("is_player_in_biome", "biome", "plains"));
        this.level.loaded = true;
        assertTrue(this.isMet("is_player_in_biome", "biome", "plains"));
    }

    @Test
    void biomesWithoutAnIdAreNoProblem() {
        this.level.biome = createBiome(true, 0.8F);
        assertFalse(this.isMet("is_player_in_biome", "biome", "plains"));
    }

    @Test
    void entitiesAreNearbyWithinTheRadius() {
        this.level.addEntity(EntityTypes.PIG, new Vec3(8.5D, 64.0D, 0.5D));

        assertTrue(this.isMet("is_entity_nearby"));
        assertTrue(this.isMet("is_entity_nearby", "entity", "pig", "radius", "7.6"));
        assertFalse(this.isMet("is_entity_nearby", "entity", "pig", "radius", "7.5"));
        assertFalse(this.isMet("is_entity_nearby", "entity", "cow", "radius", "10"));
    }

    /**
     * The registry of the game returns pigs for everything it doesn't know.
     */
    @ParameterizedTest
    @CsvSource({"mymod:unknown, 10", "'', 10", "not an id, 10", "pig, ''", "pig, nonsense", "pig, -1"})
    void entitiesAndRadiusesThatMakeNoSenseAreNeverNearby(String entity, String radius) {
        this.level.addEntity(EntityTypes.PIG, new Vec3(0.5D, 64.0D, 0.5D));
        assertFalse(this.isMet("is_entity_nearby", "entity", entity, "radius", radius));
    }

    // ---------------------------------------- Structures and Raids ----------------------------------------

    private void addStructure(Identifier id) {
        ResourceKey<Structure> key = ResourceKey.create(Registries.STRUCTURE, id);
        Structure structure = TestInstances.allocate(DesertPyramidStructure.class);
        MappedRegistry<Structure> registry = new MappedRegistry<>(Registries.STRUCTURE, Lifecycle.stable());
        registry.register(key, structure, RegistrationInfo.BUILT_IN);
        this.level.registries = new RegistryAccess.ImmutableRegistryAccess(List.of(registry.freeze()));
        this.level.structures = new StructureManager(null, null, null) {

            @Override
            public Map<Structure, LongSet> getAllStructuresAt(BlockPos pos) {
                return Map.of(structure, LongSet.of(0L));
            }

            /** The structure only goes through the chunk, and not through the position of the player. */
            @Override
            public void fillStartsForStructure(Structure structure, LongSet references, Consumer<StructureStart> consumer) {
            }

        };
    }

    @Test
    void serversLookUpStructuresThemselves() {
        this.addStructure(Identifier.withDefaultNamespace("desert_pyramid"));

        assertTrue(this.isMet("is_player_in_structure", "structure", "minecraft:desert_pyramid"));
        assertTrue(this.isMet("spiffy_is_player_in_structure", "structure", " desert_pyramid ", "precision", "CHUNK"));
        for (String precision : List.of("bounding_box", "piece", "nonsense", "")) assertFalse(this.isMet("is_player_in_structure", "structure", "desert_pyramid", "precision", precision), precision);
        for (String structure : List.of("minecraft:mansion", "", "not an id")) assertFalse(this.isMet("is_player_in_structure", "structure", structure), structure);
    }

    @Test
    void raidsCountForLivingPlayersInTheirArea() {
        assertFalse(this.isMet("is_in_active_raid_area"));
        this.level.raidPos = this.player.blockPosition();
        assertTrue(this.isMet("is_in_active_raid_area"));
        this.player.alive = false;
        assertFalse(this.isMet("is_in_active_raid_area"));
    }

    /**
     * They work in every thread on the client, so nothing else stops them from reading the world in the wrong one.
     */
    @ParameterizedTest
    @ValueSource(strings = {"is_player_in_structure", "is_in_active_raid_area", "is_raining", "is_entity_nearby"})
    void nothingReadsTheWorldOfAServerInOtherThreads(String id) {
        this.addStructure(Identifier.withDefaultNamespace("village_plains"));
        this.level.raidPos = this.player.blockPosition();
        this.setOnServerThread(false);

        ConditionContext context = ConditionContext.of(this.player);
        assertEquals(ConditionResult.NOT_MET, ConditionInstance.of(id).check(context));
        assertEquals(ConditionResult.NOT_MET, ConditionInstance.of(id).negate().check(context));
    }

}
