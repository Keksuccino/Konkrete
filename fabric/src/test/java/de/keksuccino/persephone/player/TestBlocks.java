package de.keksuccino.persephone.player;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import java.util.HashMap;
import java.util.Map;

/**
 * Blocks in real sections of chunks. Sections without blocks don't exist, like in chunks that aren't loaded.
 */
final class TestBlocks {

    private final Map<Long, LevelChunkSection> sections = new HashMap<>();

    LevelChunkSection getSection(int x, int y, int z) {
        return this.sections.get(SectionPos.asLong(x, y, z));
    }

    void set(int x, int y, int z, BlockState state) {
        LevelChunkSection section = this.sections.computeIfAbsent(SectionPos.asLong(x >> 4, y >> 4, z >> 4), key -> new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY)), null));
        section.setBlockState(x & 15, y & 15, z & 15, state);
    }

    /** A wall from west to east. */
    void fillWall(int minX, int minY, int maxX, int maxY, int z, BlockState state) {
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) this.set(x, y, z, state);
        }
    }

    BlockState get(int x, int y, int z) {
        LevelChunkSection section = this.getSection(x >> 4, y >> 4, z >> 4);
        return (section != null) ? section.getBlockState(x & 15, y & 15, z & 15) : Blocks.AIR.defaultBlockState();
    }

}
