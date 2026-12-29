package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.input.KeyMappings;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.options.MinecraftOptions;
import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The {@link ParameterLookups} that only work on the client. Dedicated servers must never load this class.
 */
@ApiStatus.Internal
public final class ClientLookups {

    private static final long SERVER_TIMEOUT_MILLIS = 500L;

    private ClientLookups() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    public static void registerAll() {
        ParameterLookups.register(ParameterLookups.MINECRAFT_OPTIONS, context -> MinecraftOptions.getAll().stream().map(option -> ParameterLookup.Entry.of(option.getName())).toList());
        ParameterLookups.register(ParameterLookups.KEYBINDS, context -> KeyMappings.getAll().stream().map(key -> new ParameterLookup.Entry(key.getName(), Component.translatable(key.getName()).getString())).toList());
        ParameterLookups.register(ParameterLookups.SERVERS, context -> getServers());
        ParameterLookups.register(ParameterLookups.WORLDS, context -> LocalLevels.getAll().stream().map(level -> ParameterLookup.Entry.of(level.levelName)).toList());
        ParameterLookups.register(ParameterLookups.NBT_STORAGES, context -> getNbtStorages());
    }

    /**
     * Reads the file of the server list, like the multiplayer screen does it every time it opens.
     */
    @NotNull
    private static List<ParameterLookup.Entry> getServers() {
        ServerList servers = new ServerList(Minecraft.getInstance());
        servers.load();
        List<ParameterLookup.Entry> entries = new ArrayList<>(servers.size());
        for (int i = 0; i < servers.size(); i++) {
            ServerData server = servers.get(i);
            entries.add(new ParameterLookup.Entry(server.ip, server.name));
        }
        return entries;
    }

    /**
     * Only the thread of the server can read them safely. It answers within a tick, and the timeout is only there so a server that hangs can't freeze the game.
     */
    @NotNull
    private static List<ParameterLookup.Entry> getNbtStorages() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return List.of();
        return server.submit(() -> server.getCommandStorage().keys().map(id -> ParameterLookup.Entry.of(id.toString())).sorted((first, second) -> first.value().compareTo(second.value())).toList())
                .completeOnTimeout(List.of(), SERVER_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).exceptionally(ex -> List.of()).join();
    }

}
