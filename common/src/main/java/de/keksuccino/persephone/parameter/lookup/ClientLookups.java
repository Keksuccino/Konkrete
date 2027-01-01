package de.keksuccino.persephone.parameter.lookup;

import de.keksuccino.persephone.input.KeyInput;
import de.keksuccino.persephone.input.KeyMappings;
import de.keksuccino.persephone.level.LevelNames;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.level.LocalLevels;
import de.keksuccino.persephone.level.PlayerStructures;
import de.keksuccino.persephone.level.StructureUtils;
import de.keksuccino.persephone.options.MinecraftOptions;
import de.keksuccino.persephone.parameter.ParameterLookup;
import de.keksuccino.persephone.parameter.ParameterLookups;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.SortedMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The {@link ParameterLookups} that only work on the client. Dedicated servers must never load this class.
 */
@ApiStatus.Internal
public final class ClientLookups {

    private static final long SERVER_TIMEOUT_MILLIS = 500L;
    /** Fabric has an own pack for the resources of every mod. Their titles all start with this key. */
    private static final String FABRIC_MOD_PACK_TITLE = "pack.name.fabricMod";
    private static final Comparator<ParameterLookup.Entry> BY_NAME = Comparator.comparing(ParameterLookup.Entry::displayName, String.CASE_INSENSITIVE_ORDER).thenComparing(ParameterLookup.Entry::value);
    private static final ServerStructures SERVER_STRUCTURES = new ServerStructures(LevelTopicClient::getSession, PlayerStructures::fetchAll);

    private ClientLookups() {
    }

    /**
     * Gets called by Persephone while the game starts, never call this yourself.
     */
    public static void registerAll() {
        ParameterLookups.register(ParameterLookups.MINECRAFT_OPTIONS, () -> MinecraftOptions.getAll().stream().map(option -> ParameterLookup.Entry.of(option.getName())).toList());
        ParameterLookups.register(ParameterLookups.KEYBINDS, () -> KeyMappings.getAll().stream().map(key -> new ParameterLookup.Entry(key.getName(), Component.translatable(key.getName()).getString())).toList());
        ParameterLookups.register(ParameterLookups.KEYS, () -> KeyInput.getKeys().stream().map(key -> new ParameterLookup.Entry(key.getName(), key.getDisplayName().getString())).toList());
        ParameterLookups.register(ParameterLookups.LANGUAGES, () -> getLanguages(Minecraft.getInstance().getLanguageManager().getLanguages(), Minecraft.getInstance().getLanguageManager().getSelected()));
        ParameterLookups.register(ParameterLookups.RESOURCE_PACKS, () -> getResourcePacks(Minecraft.getInstance().getResourcePackRepository()));
        ParameterLookups.register(ParameterLookups.SERVERS, ClientLookups::getServers);
        ParameterLookups.register(ParameterLookups.WORLDS, () -> LocalLevels.getAll().stream().map(level -> ParameterLookup.Entry.of(level.displayName)).toList());
        ParameterLookups.register(ParameterLookups.NBT_STORAGES, ClientLookups::getNbtStorages);
        ParameterLookups.register(ParameterLookups.BIOMES, ClientLookups::getBiomes);
        ParameterLookups.register(ParameterLookups.DIMENSIONS, ClientLookups::getDimensions);
        ParameterLookups.register(ParameterLookups.STRUCTURES, ClientLookups::getStructures);
    }

    /**
     * @param languages Their codes and details, sorted by the code.
     */
    @NotNull
    static List<ParameterLookup.Entry> getLanguages(@NotNull SortedMap<String, LanguageInfo> languages, @NotNull String current) {
        List<ParameterLookup.Entry> entries = new ArrayList<>(languages.size());
        languages.forEach((code, language) -> {
            ParameterLookup.Entry entry = new ParameterLookup.Entry(code, language.toComponent().getString());
            if (code.equals(current)) entries.addFirst(entry);
            else entries.add(entry);
        });
        return entries;
    }

    /**
     * Only has the packs that the menu for resource packs shows. NeoForge never returns the hidden packs of mods here, but Fabric does.
     */
    @NotNull
    static List<ParameterLookup.Entry> getResourcePacks(@NotNull PackRepository repository) {
        return repository.getAvailableIds().stream().map(repository::getPack).filter(pack -> (pack != null) && !isFabricModPack(pack)).map(pack -> new ParameterLookup.Entry(pack.getId(), pack.getTitle().getString())).sorted(BY_NAME).toList();
    }

    private static boolean isFabricModPack(@NotNull Pack pack) {
        return (pack.getTitle().getContents() instanceof TranslatableContents title) && title.getKey().startsWith(FABRIC_MOD_PACK_TITLE);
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

    /**
     * The list of biomes is different in every world, because data packs can add some, so the client only knows the ones of its connection.
     */
    @NotNull
    private static List<ParameterLookup.Entry> getBiomes() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return List.of();
        return getNamedEntries(connection.registryAccess().lookupOrThrow(Registries.BIOME).registryKeySet(), LevelNames::getBiomeName);
    }

    @NotNull
    private static List<ParameterLookup.Entry> getDimensions() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return getNamedEntries((connection != null) ? connection.levels() : List.of(Level.OVERWORLD, Level.NETHER, Level.END), LevelNames::getDimensionName);
    }

    @NotNull
    private static List<ParameterLookup.Entry> getStructures() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        // This registry never changes while the world is open, so there is no need to wait for the thread of the server
        List<ResourceKey<Structure>> structures = (server != null) ? StructureUtils.getAllStructures(server.registryAccess()) : SERVER_STRUCTURES.get().stream().map(id -> ResourceKey.create(Registries.STRUCTURE, id)).toList();
        return getNamedEntries(structures, ClientLookups::getStructureName);
    }

    /**
     * Minecraft has no names for structures, but mods can add some with this translation key, like {@code structure.minecraft.mansion}. Without a translation, the name is the ID.
     */
    @NotNull
    private static Component getStructureName(@NotNull ResourceKey<Structure> structure) {
        Identifier id = structure.identifier();
        return Component.translatableWithFallback(Util.makeDescriptionId("structure", id), id.toString());
    }

    @NotNull
    static <T> List<ParameterLookup.Entry> getNamedEntries(@NotNull Collection<ResourceKey<T>> keys, @NotNull Function<ResourceKey<T>, Component> name) {
        return keys.stream().map(key -> new ParameterLookup.Entry(key.identifier().toString(), name.apply(key).getString())).sorted(CommonLookups.BY_ID).toList();
    }

}
