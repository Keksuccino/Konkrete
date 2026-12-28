package de.keksuccino.persephone.level.raid;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * The state of a raid at one moment.
 *
 * @param totalWaves All waves of the raid, including the bonus wave if it has one.
 * @param currentWave How many waves spawned so far. 0 before the first one.
 * @param raiders The raiders that are still alive, sorted by their wave.
 */
public record RaidSnapshot(int totalWaves, int currentWave, @NotNull List<Raider> raiders) {

    public RaidSnapshot {
        totalWaves = Math.max(0, totalWaves);
        currentWave = Math.max(0, currentWave);
        raiders = List.copyOf(raiders);
    }

    public int remainingWaves() {
        return Math.max(0, this.totalWaves - this.currentWave);
    }

    /**
     * @param type The ID of the entity type, like {@code minecraft:pillager}.
     */
    public record Raider(@NotNull Identifier type, @NotNull UUID uuid) {
    }

}
