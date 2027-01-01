package de.keksuccino.persephone.level;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;

/**
 * Tells how the weather is at a certain place. Works on the client and the server, but only in the thread of the level.
 */
public final class WeatherUtils {

    private WeatherUtils() {
    }

    /**
     * Returns if it rains or snows at a position, which depends on the biome and the height. Fast enough for every frame.
     *
     * <p>Roofs don't matter, so this also returns {@link Biome.Precipitation#RAIN} inside of a house while it rains outside. Use {@link Level#precipitationAt(BlockPos)} to find out if the rain really reaches the position.</p>
     *
     * @return {@link Biome.Precipitation#NONE} while the weather is clear, in biomes without rain and snow, like deserts, and where the chunk isn't loaded.
     */
    @NotNull
    public static Biome.Precipitation getPrecipitation(@NotNull Level level, @NotNull BlockPos pos) {
        Holder<Biome> biome = level.isRaining() ? BiomeUtils.getBiome(level, pos) : null;
        return (biome != null) ? biome.value().getPrecipitationAt(pos, level.getSeaLevel()) : Biome.Precipitation.NONE;
    }

}
