package de.keksuccino.persephone.condition.conditions.world;

import de.keksuccino.persephone.condition.ConditionContext;
import de.keksuccino.persephone.condition.conditions.BuiltInCondition;
import de.keksuccino.persephone.networking.PersephonePackets;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The base of conditions about the place of a player that need something only the server knows, like structures. On the server, they look it up in the level. On the client, they use what the server told about the own player, so for
 * other players, the condition counts as not met there.
 */
abstract class ServerDataCondition extends BuiltInCondition {

    protected ServerDataCondition(@NotNull String id, @NotNull Parameter... parameters) {
        super(id, Category.WORLD, Availability.WORLD, parameters);
    }

    /**
     * Only gets called in the thread of the server.
     */
    protected abstract boolean isMetOnServer(@NotNull ParameterValues values, @NotNull ServerLevel level, @NotNull Player player);

    /**
     * Gets called in every thread, and only for the own player. Classes of the client have to stay in an own nested class, because dedicated servers load this one too.
     */
    protected abstract boolean isMetOnClient(@NotNull ParameterValues values);

    /**
     * If the server already told what {@link #isMetOnClient} needs. Also has to ask the server if nothing did that yet. Gets called like {@link #isMetOnClient}, and only if the server can answer.
     */
    protected abstract boolean isKnownOnClient(@NotNull ParameterValues values);

    /**
     * Servers without Persephone never answer, so there is nothing to wait for.
     */
    @Override
    public final boolean isLoading(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        Player player = context.getPlayer();
        if ((player == null) || !player.level().isClientSide()) return false;
        return ClientState.isOwnPlayer(player) && PersephonePackets.CHANNEL.isServerReady() && !this.isKnownOnClient(values);
    }

    /**
     * @throws IllegalStateException In the wrong thread of a server. {@link #canRunAsync()} can't prevent that, because what the client knows works in every thread. Returning false would be wrong, because negated conditions would be met then.
     */
    @Override
    public final boolean isMet(@NotNull ParameterValues values, @NotNull ConditionContext context) {
        Player player = context.getPlayer();
        if (player == null) return false;
        if (player.level() instanceof ServerLevel level) {
            if (!context.isOnOwnThread()) throw new IllegalStateException("For players of a server, this condition only works in the thread of the server");
            return this.isMetOnServer(values, level, player);
        }
        return context.isClientSide() && ClientState.isOwnPlayer(player) && this.isMetOnClient(values);
    }

    /**
     * Its own class, so dedicated servers never load classes of the client.
     */
    private static final class ClientState {

        private static boolean isOwnPlayer(@NotNull Player player) {
            return player == Minecraft.getInstance().player;
        }

    }

}
