package de.keksuccino.persephone.player;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Duration;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SightLineTest {

    private final TestBlocks blocks = new TestBlocks();

    @BeforeAll
    static void createRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private boolean isFree(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        return new SightLine(this.blocks::getSection, new Vec3(fromX, fromY, fromZ)).isFree(toX, toY, toZ);
    }

    @Test
    void onlyOpaqueBlocksHideSomething() {
        for (Block block : List.of(Blocks.STONE, Blocks.DIRT, Blocks.OAK_LOG)) {
            this.blocks.set(0, 64, -5, block.defaultBlockState());
            assertFalse(this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, -10.0D), block.toString());
        }
        for (Block block : List.of(Blocks.AIR, Blocks.GLASS, Blocks.OAK_LEAVES, Blocks.OAK_DOOR, Blocks.SHORT_GRASS, Blocks.WATER, Blocks.ICE)) {
            this.blocks.set(0, 64, -5, block.defaultBlockState());
            assertTrue(this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, -10.0D), block.toString());
        }
    }

    @Test
    void thingsBehindGlassCanStillBeHidden() {
        this.blocks.set(0, 64, -3, Blocks.GLASS.defaultBlockState());
        this.blocks.set(0, 64, -4, Blocks.STONE.defaultBlockState());
        assertFalse(this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, -10.0D));
    }

    @ParameterizedTest
    @CsvSource({"BOTTOM, 64.4, false", "BOTTOM, 64.6, true", "TOP, 64.4, true", "TOP, 64.6, false", "DOUBLE, 64.4, false", "DOUBLE, 64.6, false"})
    void slabsOnlyHideWhatIsBehindTheirHalf(SlabType type, double height, boolean free) {
        this.blocks.set(0, 64, -5, Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, type));
        assertEquals(free, this.isFree(0.5D, height, 0.5D, 0.5D, height, -10.0D));
        // The camera can also be in the free half of the same block
        assertEquals(free, this.isFree(0.5D, height, -4.5D, 0.5D, height, -10.0D));
    }

    /** Most entities stand on a block, and paintings hang on one. */
    @Test
    void blocksThatTouchTheTargetHideNothing() {
        this.blocks.set(0, 63, -5, Blocks.STONE.defaultBlockState());
        assertTrue(this.isFree(0.5D, 66.0D, 0.5D, 0.5D, 64.0D, -4.5D));
        assertFalse(this.isFree(0.5D, 66.0D, 0.5D, 0.5D, 63.9D, -4.5D));
        assertFalse(this.isFree(0.5D, 62.0D, 0.5D, 0.5D, 64.0D, -4.5D));
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.5D})
    void strangeTargetsDontFreezeTheGame(double z) {
        this.blocks.set(0, 64, -5, Blocks.STONE.defaultBlockState());
        assertTimeoutPreemptively(Duration.ofSeconds(10L), () -> this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, z));
    }

    /** Servers can make display entities as big as they want. */
    @Test
    void targetsFarOutsideOfTheWorldDontFreezeTheGame() {
        assertTrue(assertTimeoutPreemptively(Duration.ofSeconds(10L), () -> this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, -1.0E12D)));
        this.blocks.set(0, 64, -5, Blocks.STONE.defaultBlockState());
        assertFalse(this.isFree(0.5D, 64.5D, 0.5D, 0.5D, 64.5D, -1.0E12D));
    }

    /**
     * Compares many random lines with the slow way of the game. All of them share one object, because it remembers things between two lines.
     */
    @Test
    void findsTheSameBlocksAsTheGame() {
        Random random = new Random(42L);
        List<BlockState> states = List.of(Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState(), Blocks.GLASS.defaultBlockState());
        for (int i = 0; i < 900; i++) this.blocks.set(random.nextInt(40) - 20, random.nextInt(40) + 44, random.nextInt(40) - 20, states.get(random.nextInt(states.size())));
        int free = 0;
        for (int i = 0; i < 20; i++) {
            Vec3 from = randomPoint(random);
            SightLine line = new SightLine(this.blocks::getSection, from);
            for (int j = 0; j < 250; j++) {
                Vec3 to = randomPoint(random);
                boolean expected = this.isFreeInTheGame(from, to);
                // The second time, the blocking block is already known
                for (int k = 0; k < 2; k++) assertEquals(expected, line.isFree(to.x, to.y, to.z), from + " to " + to);
                if (expected) free++;
            }
        }
        // Otherwise, this would test nothing
        assertTrue((free > 500) && (free < 4500), free + " of 5000 are free");
    }

    private static Vec3 randomPoint(Random random) {
        return new Vec3((random.nextDouble() * 44.0D) - 22.0D, (random.nextDouble() * 44.0D) + 42.0D, (random.nextDouble() * 44.0D) - 22.0D);
    }

    private boolean isFreeInTheGame(Vec3 from, Vec3 to) {
        Vec3 end = to.add(from.subtract(to).normalize().scale(0.01D));
        return BlockGetter.<Boolean, Object>traverseBlocks(from, end, this, (context, pos) -> (this.blocks.get(pos.getX(), pos.getY(), pos.getZ()).getOcclusionShape().clip(from, end, pos.immutable()) != null) ? Boolean.FALSE : null, context -> Boolean.TRUE);
    }

}
