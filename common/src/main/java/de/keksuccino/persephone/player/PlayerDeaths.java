package de.keksuccino.persephone.player;

import de.keksuccino.persephone.level.LevelHook;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells when and how the player of this client died.
 */
public final class PlayerDeaths {

    /** Runs right after the death screen opened, or after the player asked for the respawn if the world has no death screen. */
    public static final LevelHook<PlayerDeath> DIED = new LevelHook<>("player died", () -> {});

    @Nullable
    private static volatile PlayerDeath last;

    private PlayerDeaths() {
    }

    /**
     * Works in every thread.
     *
     * @return The last death since the game started, also if it was in another world. NULL if there was none.
     */
    @Nullable
    public static PlayerDeath getLast() {
        return last;
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onDied(@NotNull LocalPlayer player, @NotNull Component message) {
        Level level = player.level();
        PlayerDeath death = new PlayerDeath(message, ComponentConverter.toPlainText(message), ComponentConverter.toJson(message, level.registryAccess()), level.dimension(), player.position());
        last = death;
        DIED.run(death);
    }

}
