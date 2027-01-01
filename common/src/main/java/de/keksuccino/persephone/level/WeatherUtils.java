package de.keksuccino.persephone.level;

import net.minecraft.core.BlockPos;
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
     * @return {@link Biome.Precipitation#NONE} while the weather is clear, and in biomes without rain and snow, like deserts.
     */
    @NotNull
    public static Biome.Precipitation getPrecipitation(@NotNull Level level, @NotNull BlockPos pos) {
        return level.isRaining() ? level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel()) : Biome.Precipitation.NONE;
    }

}
