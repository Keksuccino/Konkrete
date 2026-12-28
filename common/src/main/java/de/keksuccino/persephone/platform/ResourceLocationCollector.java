package de.keksuccino.persephone.platform;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceFilterSection;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Asks every pack for all of its files. Mods can add their own types of packs, so a pack that does something wrong must never break the result of the other ones.
 *
 * <p>Vanilla packs normally can't list the root of a namespace, because they don't support empty directories. The mixins for {@link net.minecraft.server.packs.FilePackResources},
 * {@link net.minecraft.server.packs.PathPackResources} and {@link net.minecraft.server.packs.FixedPathPackResources} add that.</p>
 */
final class ResourceLocationCollector {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String NAMESPACE_ROOT = "";

    private ResourceLocationCollector() {
    }

    @NotNull
    static Set<Identifier> collect(@NotNull ResourceManager resourceManager) {
        List<PackResources> packs;
        try (Stream<PackResources> packStream = resourceManager.listPacks()) {
            packs = packStream.toList();
        }
        Set<Identifier> locations = new LinkedHashSet<>();
        // Starts with the pack that has the lowest priority
        for (PackResources pack : packs) {
            removeFilteredLocations(pack, locations);
            addLocations(pack, locations);
        }
        return Collections.unmodifiableSet(locations);
    }

    /**
     * Packs can hide files of the packs below them, but not their own ones.
     */
    private static void removeFilteredLocations(@NotNull PackResources pack, @NotNull Set<Identifier> locations) {
        try {
            ResourceFilterSection filter = pack.getMetadataSection(ResourceFilterSection.TYPE);
            if (filter != null) locations.removeIf(location -> filter.isNamespaceFiltered(location.getNamespace()) && filter.isPathFiltered(location.getPath()));
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read the filter of the resource pack '{}'!", pack.packId(), ex);
        }
    }

    private static void addLocations(@NotNull PackResources pack, @NotNull Set<Identifier> locations) {
        try {
            for (String namespace : Set.copyOf(pack.getNamespaces(PackType.CLIENT_RESOURCES))) {
                addLocations(pack, namespace, locations);
            }
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to get the namespaces of the resource pack '{}'!", pack.packId(), ex);
        }
    }

    private static void addLocations(@NotNull PackResources pack, @NotNull String namespace, @NotNull Set<Identifier> locations) {
        if (!Identifier.isValidNamespace(namespace)) return;
        try {
            pack.listResources(PackType.CLIENT_RESOURCES, namespace, NAMESPACE_ROOT, (location, content) -> {
                if (location.getNamespace().equals(namespace) && !location.getPath().endsWith(PackResources.METADATA_EXTENSION)) locations.add(location);
            });
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] Failed to list the files of '{}' in the resource pack '{}'!", namespace, pack.packId(), ex);
        }
    }

}
