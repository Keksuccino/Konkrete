package de.keksuccino.persephone.level;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds biomes. Works on the client and the server, but only in the thread of the level.
 */
public final class BiomeUtils {

    private BiomeUtils() {
    }

    /**
     * Returns the biome at a position. Fast enough for every frame.
     *
     * <p>Unlike {@link Level#getBiome(BlockPos)}, this knows if the chunk of the position is there. Vanilla returns the plains biome for all missing chunks on the client, for example while a world loads.</p>
     *
     * @return NULL if the chunk isn't loaded, so nobody knows the biome.
     */
    @Nullable
    public static Holder<Biome> getBiome(@NotNull Level level, @NotNull BlockPos pos) {
        // Always ask the chunk source, because on the client, Level#hasChunk returns true for all chunks. Level#isLoaded is false above and below the world, but these places have a biome.
        boolean loaded = level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return loaded ? level.getBiome(pos) : null;
    }

}
