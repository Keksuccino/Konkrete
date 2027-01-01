package de.keksuccino.persephone.testing;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import java.util.Collection;
import java.util.List;

/**
 * The level of a server without the server, the same one everywhere. Entities get searched with the real code of the game. Needs the registries of the game.
 */
public final class TestLevel extends ServerLevel {

    public boolean raining;
    public boolean thundering;
    public boolean hardcore;
    public Difficulty difficulty;
    public Holder<Biome> biome;
    public ResourceKey<Level> dimension;
    /** Where a raid is, or NULL. */
    public BlockPos raidPos;
    public RegistryAccess registries;
    public StructureManager structures;
    /** If the chunks are there. */
    public boolean loaded;
    private EntitySectionStorage<Entity> entities;

    private TestLevel() {
        super(null, null, null, null, null, null, null, false);
    }

    public static TestLevel create() {
        TestLevel level = TestInstances.allocate(TestLevel.class);
        level.difficulty = Difficulty.NORMAL;
        level.dimension = Level.OVERWORLD;
        level.loaded = true;
        level.entities = new EntitySectionStorage<>(Entity.class, chunk -> Visibility.TICKING);
        return level;
    }

    /**
     * @param pos The position of its feet.
     */
    public void addEntity(EntityType<?> type, Vec3 pos) {
        TestEntity entity = TestInstances.allocate(TestEntity.class);
        entity.type = type;
        this.add(entity, type, pos);
    }

    public TestPlayer addPlayer(Vec3 pos) {
        TestPlayer player = TestInstances.allocate(TestPlayer.class);
        player.level = this;
        player.pos = pos;
        player.alive = true;
        this.add(player, EntityTypes.PLAYER, pos);
        return player;
    }

    private void add(Entity entity, EntityType<?> type, Vec3 pos) {
        entity.setBoundingBox(type.getSpawnAABB(pos.x, pos.y, pos.z));
        this.entities.getOrCreateSection(SectionPos.asLong(BlockPos.containing(pos))).add(entity);
    }

    @Override
    protected LevelEntityGetter<Entity> getEntities() {
        return new LevelEntityGetterAdapter<>(new EntityLookup<>(), this.entities);
    }

    @Override
    public Collection<EnderDragonPart> dragonParts() {
        return List.of();
    }

    @Override
    public boolean isRaining() {
        return this.raining;
    }

    @Override
    public boolean isThundering() {
        return this.thundering;
    }

    @Override
    public LevelData getLevelData() {
        return new ClientLevel.ClientLevelData(this.difficulty, this.hardcore, false);
    }

    @Override
    public Holder<Biome> getBiome(int x, int y, int z) {
        return this.biome;
    }

    @Override
    public int getSeaLevel() {
        return 63;
    }

    @Override
    public ResourceKey<Level> dimension() {
        return this.dimension;
    }

    @Override
    public boolean isLoaded(BlockPos pos) {
        return this.loaded;
    }

    @Override
    public ServerChunkCache getChunkSource() {
        TestChunks chunks = TestInstances.allocate(TestChunks.class);
        chunks.loaded = this.loaded;
        return chunks;
    }

    @Override
    public RegistryAccess registryAccess() {
        return this.registries;
    }

    @Override
    public StructureManager structureManager() {
        return this.structures;
    }

    @Override
    public Raid getRaidAt(BlockPos pos) {
        return pos.equals(this.raidPos) ? TestInstances.allocate(Raid.class) : null;
    }

    public static final class TestPlayer extends ServerPlayer {

        private TestLevel level;
        private Vec3 pos;
        public boolean alive;

        private TestPlayer() {
            super(null, null, null, null);
        }

        @Override
        public ServerLevel level() {
            return this.level;
        }

        @Override
        public Vec3 position() {
            return this.pos;
        }

        @Override
        public BlockPos blockPosition() {
            return BlockPos.containing(this.pos);
        }

        @Override
        public EntityType<?> getType() {
            return EntityTypes.PLAYER;
        }

        @Override
        public boolean isAlive() {
            return this.alive;
        }

    }

    private static final class TestChunks extends ServerChunkCache {

        private boolean loaded;

        private TestChunks() {
            super(null, null, null, null, null, null, 0, 0, false, null);
        }

        @Override
        public boolean hasChunk(int x, int z) {
            return this.loaded;
        }

    }

    private static final class TestEntity extends Entity {

        private EntityType<?> type;

        private TestEntity() {
            super(null, null);
        }

        @Override
        public EntityType<?> getType() {
            return this.type;
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder entityData) {
        }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
            return false;
        }

        @Override
        protected void readAdditionalSaveData(ValueInput input) {
        }

        @Override
        protected void addAdditionalSaveData(ValueOutput output) {
        }

    }

}
