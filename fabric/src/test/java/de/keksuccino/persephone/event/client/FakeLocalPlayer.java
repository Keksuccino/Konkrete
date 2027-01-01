package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.testing.TestInstances;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * The player of a client without the running game. They can join worlds, where the same place always has the biome, the dimension and the weather of this class.
 */
final class FakeLocalPlayer extends LocalPlayer {

    Holder<Biome> biome;
    ResourceKey<Level> dimension = Level.OVERWORLD;
    boolean raining;
    boolean thundering;
    boolean loaded;
    boolean chunkLoaded;
    private FakeLevel level;

    private FakeLocalPlayer() {
        super(null, null, null, null, null, null, false, null, null);
    }

    /**
     * Joins a new world that already finished loading. {@link #leave()} has to get called after the test.
     */
    static FakeLocalPlayer join(ResourceKey<Biome> biome) {
        FakeLocalPlayer player = TestInstances.allocate(FakeLocalPlayer.class);
        player.dimension = Level.OVERWORLD;
        player.loaded = true;
        player.chunkLoaded = true;
        player.setBiome(biome);
        player.level = TestInstances.allocate(FakeLevel.class);
        player.level.player = player;
        player.level.chunks = TestInstances.allocate(FakeChunks.class);
        player.level.chunks.player = player;
        FakeConnection connection = TestInstances.allocate(FakeConnection.class);
        connection.player = player;
        TestInstances.setField(LocalPlayer.class, "connection", player, connection);
        Minecraft minecraft = TestInstances.allocate(Minecraft.class);
        minecraft.player = player;
        TestInstances.setField(Minecraft.class, "instance", null, minecraft);
        return player;
    }

    static void leave() {
        TestInstances.setField(Minecraft.class, "instance", null, TestInstances.allocate(Minecraft.class));
    }

    /**
     * Has to get called after all tests, because other ones expect that there is no game.
     */
    static void closeGame() {
        TestInstances.setField(Minecraft.class, "instance", null, null);
    }

    static void endTick() {
        ClientHooks.TICK_END.run();
    }

    void setBiome(ResourceKey<Biome> biome) {
        this.biome = Holder.Reference.createStandAlone(new HolderOwner<>() {}, biome);
    }

    @Override
    public Level level() {
        return this.level;
    }

    @Override
    public BlockPos blockPosition() {
        return BlockPos.ZERO;
    }

    private static final class FakeConnection extends ClientPacketListener {

        private FakeLocalPlayer player;

        private FakeConnection() {
            super(null, null, null);
        }

        @Override
        public boolean hasClientLoaded() {
            return this.player.loaded;
        }

    }

    private static final class FakeLevel extends ClientLevel {

        private FakeLocalPlayer player;
        private FakeChunks chunks;

        private FakeLevel() {
            super(null, null, null, null, 0, 0, null, 0);
        }

        @Override
        public ClientChunkCache getChunkSource() {
            return this.chunks;
        }

        @Override
        public ResourceKey<Level> dimension() {
            return this.player.dimension;
        }

        @Override
        public Holder<Biome> getBiome(int x, int y, int z) {
            return this.player.biome;
        }

        @Override
        public boolean isRaining() {
            return this.player.raining;
        }

        @Override
        public boolean isThundering() {
            return this.player.thundering;
        }

    }

    private static final class FakeChunks extends ClientChunkCache {

        private FakeLocalPlayer player;

        private FakeChunks() {
            super(null, 0);
        }

        @Override
        public boolean hasChunk(int x, int z) {
            return this.player.chunkLoaded;
        }

    }

}
