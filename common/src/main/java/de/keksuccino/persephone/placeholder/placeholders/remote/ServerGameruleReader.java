package de.keksuccino.persephone.placeholder.placeholders.remote;

import de.keksuccino.persephone.placeholder.placeholders.world.GameruleValues;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Reads game rules on the server for the placeholders of players. Minecraft only tells players all of them if they have the permission for {@code /gamerule}, so that's the same here. Everyone else only
 * gets the few that every client already knows.
 *
 * <p>Other mods can allow more:</p>
 * <pre>{@code
 * // Everyone can see all game rules
 * ServerGameruleReader.addAccessRule((player, rule) -> true);
 * }</pre>
 */
public final class ServerGameruleReader {

    /** Minecraft sends these to every player who joins, and again when they change. */
    private static final Set<GameRule<?>> KNOWN_BY_EVERY_CLIENT = Set.of(GameRules.IMMEDIATE_RESPAWN, GameRules.LIMITED_CRAFTING, GameRules.REDUCED_DEBUG_INFO);
    /** More than enough for the ID of every game rule. */
    static final int MAX_NAME_LENGTH = 256;

    private static final List<BiPredicate<ServerPlayer, GameRule<?>>> ACCESS_RULES = new CopyOnWriteArrayList<>();

    private ServerGameruleReader() {
    }

    /**
     * Lets the placeholders of players without the permission for {@code /gamerule} show more game rules. Best to call while the game starts. Only has an effect on the server, or in singleplayer
     * worlds.
     *
     * @param rule Returns TRUE to let a player read a game rule. FALSE leaves the decision to the other rules. Gets called for every request, so this has to be fast.
     */
    public static void addAccessRule(@NotNull BiPredicate<ServerPlayer, GameRule<?>> rule) {
        ACCESS_RULES.add(Objects.requireNonNull(rule));
    }

    /**
     * Only works in the main thread of the server.
     */
    @NotNull
    public static ServerValue read(@NotNull ServerPlayer player, @NotNull GameruleQuery query) {
        boolean permitted = player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        return read(player.level().getServer().getGameRules(), query.name(), permitted, rule -> isAllowedByRule(player, rule));
    }

    @NotNull
    static ServerValue read(@NotNull GameRules gameRules, @Nullable String name, boolean permitted, @NotNull Predicate<GameRule<?>> accessRules) {
        if ((name == null) || (name.length() > MAX_NAME_LENGTH)) return ServerValue.EMPTY;
        return ServerValue.of(GameruleValues.getValue(gameRules, name, rule -> permitted || KNOWN_BY_EVERY_CLIENT.contains(rule) || accessRules.test(rule)));
    }

    private static boolean isAllowedByRule(@NotNull ServerPlayer player, @NotNull GameRule<?> gameRule) {
        for (BiPredicate<ServerPlayer, GameRule<?>> rule : ACCESS_RULES) {
            if (rule.test(player, gameRule)) return true;
        }
        return false;
    }

}
