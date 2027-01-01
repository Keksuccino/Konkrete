package de.keksuccino.persephone.condition.conditions;

import de.keksuccino.persephone.condition.SimpleCondition;
import de.keksuccino.persephone.level.LevelSessions;
import de.keksuccino.persephone.level.ServerAddresses;
import de.keksuccino.persephone.level.ServerInfo;
import de.keksuccino.persephone.level.ServerStatusCache;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.parameter.ParameterValues;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.jetbrains.annotations.NotNull;
import java.util.function.Predicate;

/**
 * Conditions about servers that the player can join. Only for the client.
 */
final class ServerConditions {

    private static final Parameter ADDRESS = Parameter.builder("address", ParameterType.SERVER_ADDRESS).example("mc.example.com").localizationKey("persephone.conditions.params.address").build();

    private ServerConditions() {
    }

    static void registerAll() {
        // They also have to tell the two kinds of worlds apart, so they work in both of them
        BuiltInCondition.register(builder("is_singleplayer", Category.WORLD, Availability.WORLD, values -> LevelSessions.isSingleplayer()).legacyIdentifiers("fancymenu_loading_requirement_is_singpleplayer").build());
        BuiltInCondition.register(builder("is_multiplayer", Category.WORLD, Availability.WORLD, values -> LevelSessions.isMultiplayer()).legacyIdentifiers("fancymenu_loading_requirement_is_multiplayer").build());
        BuiltInCondition.register(builder("is_server_ip", Category.SERVER, Availability.WORLD_MULTIPLAYER, ServerConditions::isOnServer).parameter(ADDRESS).mainThreadOnly().legacyIdentifiers("fancymenu_visibility_requirement_is_server_ip").build());
        BuiltInCondition.register(builder("is_server_online", Category.SERVER, Availability.EVERYWHERE, ServerConditions::isServerOnline).loadingWhile((values, context) -> isPinging(values)).parameter(ADDRESS).legacyIdentifiers("fancymenu_loading_requirement_is_server_online").build());
    }

    @NotNull
    private static SimpleCondition.Builder builder(@NotNull String id, @NotNull Category category, @NotNull Availability availability, @NotNull Predicate<ParameterValues> check) {
        return BuiltInCondition.builder(id, category, availability, (values, context) -> check.test(values)).clientOnly();
    }

    private static boolean isOnServer(@NotNull ParameterValues values) {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return (server != null) && (server.ip != null) && ServerAddresses.matches(values.getString(ADDRESS), server.ip);
    }

    private static boolean isServerOnline(@NotNull ParameterValues values) {
        String address = values.getString(ADDRESS);
        return !address.isBlank() && ServerStatusCache.get(address).isOnline();
    }

    private static boolean isPinging(@NotNull ParameterValues values) {
        String address = values.getString(ADDRESS);
        return !address.isBlank() && (ServerStatusCache.get(address).state() == ServerInfo.State.PINGING);
    }

}
