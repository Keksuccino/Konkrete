package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.placeholders.SharedParameters;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The sorted names of all players the client knows in the current world.
 */
public final class WorldPlayersListPlaceholder extends WorldPlaceholder {

    public WorldPlayersListPlaceholder() {
        super("world_players_list", Category.WORLD, "", SharedParameters.SEPARATOR);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        List<AbstractClientPlayer> players = level.players();
        List<String> names = new ArrayList<>(players.size());
        for (AbstractClientPlayer other : players) names.add(other.getName().getString());
        names.sort(null);
        return String.join(dps.getString(SharedParameters.SEPARATOR), names);
    }

}
