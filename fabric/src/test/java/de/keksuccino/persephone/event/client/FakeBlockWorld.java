package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.testing.TestInstances;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The own player in a world without the running game. Blocks change like in the game: first in the world of the client, and then the test decides what the server answers.
 */
final class FakeBlockWorld {

    final FakePlayer player = TestInstances.allocate(FakePlayer.class);
    final FakeLevel level = TestInstances.allocate(FakeLevel.class);

    private FakeBlockWorld() {
    }

    /**
     * {@link #closeGame()} has to get called after the test.
     */
    static FakeBlockWorld join() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        FakeBlockWorld world = new FakeBlockWorld();
        world.level.blocks = new HashMap<>();
        world.level.dimension = Level.OVERWORLD;
        world.player.level = world.level;
        world.player.gameMode = GameType.SURVIVAL;
        world.player.item = ItemStack.EMPTY;
        world.player.pos = BlockPos.ZERO;
        world.player.mainSupportingBlockPos = Optional.empty();
        FakeConnection connection = TestInstances.allocate(FakeConnection.class);
        connection.loaded = true;
        TestInstances.setField(LocalPlayer.class, "connection", world.player, connection);
        Minecraft minecraft = TestInstances.allocate(Minecraft.class);
        minecraft.player = world.player;
        TestInstances.setField(Minecraft.class, "instance", null, minecraft);
        return world;
    }

    static void leave() {
        Minecraft.getInstance().player = null;
    }

    static void closeGame() {
        ClientExecutor.TICK_END.runTasks();
        TestInstances.setField(Minecraft.class, "instance", null, null);
    }

    static void tick() {
        ClientHooks.TICK_END.run();
        ClientExecutor.TICK_END.runTasks();
    }

    void setLoaded(boolean loaded) {
        ((FakeConnection)this.player.connection).loaded = loaded;
    }

    // ---------------------------------------- Player ----------------------------------------

    void breakBlock(BlockPos pos) {
        BlockActions.breakBlock(pos, () -> this.level.blocks.put(pos, Blocks.AIR.defaultBlockState()) != null);
    }

    void placeBlock(BlockPos pos, BlockState state) {
        this.placeBlock(this.player, pos, state, true);
    }

    void placeBlock(Player placer, BlockPos pos, BlockState state, boolean works) {
        FakePlaceContext context = TestInstances.allocate(FakePlaceContext.class);
        context.level = this.level;
        context.player = placer;
        context.pos = pos;
        BlockActions.placeBlock(context, state, () -> {
            if (works) this.level.blocks.put(pos, state);
            return works;
        });
    }

    /**
     * @param action What the game does because of the click.
     */
    void useBlock(BlockPos pos, InteractionResult result, Runnable action) {
        BlockActions.useBlock(this.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false), () -> {
            action.run();
            return result;
        });
    }

    // ---------------------------------------- Server ----------------------------------------

    /** The server tells how a block looks now. */
    void sendBlock(BlockPos pos, BlockState state) {
        BlockActions.onServerBlock(this.level, pos, state);
    }

    /** The server is done with what the player did to the block, so the client shows the one of the server now. */
    void finish(BlockPos pos, BlockState state) {
        BlockActions.onPredictionEnded(this.level, pos);
        this.level.blocks.put(pos, state);
    }

    static final class FakePlayer extends LocalPlayer {

        FakeLevel level;
        GameType gameMode;
        ItemStack item;
        BlockPos pos;
        boolean passenger;
        boolean sprinting;
        /** NULL if the player uses nothing right now. */
        ItemStack usedItem;

        private FakePlayer() {
            super(null, null, null, null, null, null, false, null, null);
        }

        @Override
        public Level level() {
            return this.level;
        }

        @Override
        public GameType gameMode() {
            return this.gameMode;
        }

        @Override
        public ItemStack getMainHandItem() {
            return this.item;
        }

        @Override
        public BlockPos blockPosition() {
            return this.pos;
        }

        @Override
        public boolean isPassenger() {
            return this.passenger;
        }

        @Override
        public boolean isSprinting() {
            return this.sprinting;
        }

        @Override
        public ItemStack getUseItem() {
            return this.usedItem;
        }

        @Override
        public int getUseItemRemainingTicks() {
            return (this.usedItem != null) ? 32 : 0;
        }

    }

    static final class FakeLevel extends ClientLevel {

        Map<BlockPos, BlockState> blocks;
        ResourceKey<Level> dimension;
        long time;

        private FakeLevel() {
            super(null, null, null, null, 0, 0, null, 0);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return this.blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public long getGameTime() {
            return this.time;
        }

        @Override
        public ResourceKey<Level> dimension() {
            return this.dimension;
        }

    }

    private static final class FakeConnection extends ClientPacketListener {

        private boolean loaded;

        private FakeConnection() {
            super(null, null, null);
        }

        @Override
        public boolean hasClientLoaded() {
            return this.loaded;
        }

    }

    private static final class FakePlaceContext extends BlockPlaceContext {

        private Level level;
        private Player player;
        private BlockPos pos;

        private FakePlaceContext() {
            super(null, null, null, null, null);
        }

        @Override
        public Level getLevel() {
            return this.level;
        }

        @Override
        public Player getPlayer() {
            return this.player;
        }

        @Override
        public BlockPos getClickedPos() {
            return this.pos;
        }

    }

}
