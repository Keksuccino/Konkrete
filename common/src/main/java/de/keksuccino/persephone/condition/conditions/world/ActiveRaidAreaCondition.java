package de.keksuccino.persephone.condition.conditions.world;

import de.keksuccino.persephone.level.raid.ActiveRaid;
import de.keksuccino.persephone.parameter.ParameterValues;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * If the player is in the area of a raid, which is when they see its raid bar. Also counts for about 30 seconds after the raid ended, until the bar disappears.
 */
@ApiStatus.Internal
public final class ActiveRaidAreaCondition extends ServerDataCondition {

    public ActiveRaidAreaCondition() {
        super("is_in_active_raid_area");
    }

    /**
     * Uses the same rules as the game does for showing the raid bar. The game only updates the bar once per second, so this can be a bit faster.
     */
    @Override
    protected boolean isMetOnServer(@NotNull ParameterValues values, @NotNull ServerLevel level, @NotNull Player player) {
        return player.isAlive() && level.isRaided(player.blockPosition());
    }

    @Override
    protected boolean isMetOnClient(@NotNull ParameterValues values) {
        return ClientState.seesRaidBar();
    }

    @Override
    protected boolean isKnownOnClient(@NotNull ParameterValues values) {
        return ClientState.areRaidsKnown();
    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        private static boolean seesRaidBar() {
            return ActiveRaid.get() != null;
        }

        private static boolean areRaidsKnown() {
            return ActiveRaid.isKnown();
        }

    }

}
