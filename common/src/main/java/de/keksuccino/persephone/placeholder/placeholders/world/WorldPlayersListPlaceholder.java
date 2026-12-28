package de.keksuccino.persephone.placeholder.placeholders.world;

import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderCategory;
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

    private static final String SEPARATOR = "separator";
    private static final String DEFAULT_SEPARATOR = ", ";

    public WorldPlayersListPlaceholder() {
        super("world_players_list", PlaceholderCategory.WORLD, "", SEPARATOR, DEFAULT_SEPARATOR);
    }

    @Override
    @Nullable
    protected String read(@NotNull DeserializedPlaceholderString dps, @NotNull LocalPlayer player, @NotNull ClientLevel level) {
        List<AbstractClientPlayer> players = level.players();
        List<String> names = new ArrayList<>(players.size());
        for (AbstractClientPlayer other : players) names.add(other.getName().getString());
        names.sort(null);
        return String.join(dps.getString(SEPARATOR, DEFAULT_SEPARATOR), names);
    }

}
