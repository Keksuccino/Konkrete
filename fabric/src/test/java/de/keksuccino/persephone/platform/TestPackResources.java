package de.keksuccino.persephone.platform;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceFilterSection;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A pack without real files.
 */
class TestPackResources implements PackResources {

    private final List<Identifier> locations;
    private ResourceFilterSection filter;

    TestPackResources(String... locations) {
        this.locations = Stream.of(locations).map(Identifier::parse).toList();
    }

    TestPackResources hide(String namespace, String pathPrefix) {
        this.filter = new ResourceFilterSection(List.of()) {
            @Override
            public boolean isNamespaceFiltered(String candidate) {
                return candidate.equals(namespace);
            }
            @Override
            public boolean isPathFiltered(String path) {
                return path.startsWith(pathPrefix);
            }
        };
        return this;
    }

    static ResourceManager createManager(PackResources... packs) {
        return new ResourceManager() {
            @Override
            public Stream<PackResources> listPacks() {
                return Stream.of(packs);
            }
            @Override
            public Set<String> getNamespaces() {
                throw new UnsupportedOperationException();
            }
            @Override
            public Optional<Resource> getResource(Identifier location) {
                throw new UnsupportedOperationException();
            }
            @Override
            public List<Resource> getResourceStack(Identifier location) {
                throw new UnsupportedOperationException();
            }
            @Override
            public Map<Identifier, Resource> listResources(String directory, Selector filter) {
                throw new UnsupportedOperationException();
            }
            @Override
            public Map<Identifier, List<Resource>> listResourceStacks(String directory, Selector filter) {
                throw new UnsupportedOperationException();
            }
        };
    }

    @Override
    public void listResources(PackType type, String namespace, String directory, ResourceOutput output) {
        this.locations.stream().filter(location -> location.getNamespace().equals(namespace)).forEach(location -> output.accept(location, () -> {
            throw new AssertionError("Listing files must not open them");
        }));
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return this.locations.stream().map(Identifier::getNamespace).collect(Collectors.toSet());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionType<T> type) {
        return (type == ResourceFilterSection.TYPE) ? (T) this.filter : null;
    }

    @Override
    public PackLocationInfo location() {
        return new PackLocationInfo("test", Component.empty(), PackSource.DEFAULT, Optional.empty());
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        throw new UnsupportedOperationException();
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, Identifier location) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void close() {
        throw new AssertionError("The packs belong to Minecraft");
    }

}
