package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.platform.mod.ModDependency;
import de.keksuccino.persephone.platform.mod.ModInfo;
import de.keksuccino.persephone.platform.mod.ModSide;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.impl.metadata.DependencyOverrides;
import net.fabricmc.loader.impl.metadata.ModMetadataParser;
import net.fabricmc.loader.impl.metadata.ParseMetadataException;
import net.fabricmc.loader.impl.metadata.VersionOverrides;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FabricModInfoFactoryTest {

    @Test
    void readsEverythingFromCompleteMetadata() throws ParseMetadataException {
        ModContainer mod = createMod("""
                {
                    "schemaVersion": 1, "id": "example", "version": "1.2.3-beta.1", "name": "Example Mod", "description": "Does things.", "environment": "client",
                    "authors": ["Alice", {"name": "Bob", "contact": {"email": "bob@example.com"}}], "contributors": ["Carol", "Dave"], "license": ["MIT", "CC0-1.0"],
                    "contact": {"homepage": "https://example.com", "issues": "https://example.com/issues", "sources": "https://example.com/sources"},
                    "icon": {"16": "small.png", "128": "medium.png", "512": "large.png"},
                    "depends": {"minecraft": ">=26.4", "anything": "*"}, "recommends": {"recommended": "*"}, "suggests": {"suggested": "*"}, "conflicts": {"conflicting": "*"}, "breaks": {"broken": ["<1.0", ">=2.0"]}
                }
                """, createMod("{\"schemaVersion\": 1, \"id\": \"parent\", \"version\": \"1.0.0\"}", null));
        ModInfo info = FabricModInfoFactory.create(mod);
        assertEquals("example", info.id());
        assertEquals("Example Mod", info.name());
        assertEquals("1.2.3-beta.1", info.version());
        assertEquals("Does things.", info.description());
        assertEquals(List.of("Alice", "Bob"), info.authors());
        assertEquals("Carol, Dave", info.credits());
        assertEquals("MIT, CC0-1.0", info.license());
        assertEquals("https://example.com", info.homepage());
        assertEquals("https://example.com/issues", info.issueTracker());
        assertEquals("https://example.com/sources", info.sourceCode());
        assertEquals("medium.png", info.iconPath());
        assertEquals(ModSide.CLIENT, info.side());
        assertEquals("parent", info.parentId());
        assertEquals(new ModDependency("minecraft", ModDependency.Type.REQUIRED, ">=26.4"), info.getDependency("minecraft"));
        assertEquals(new ModDependency("anything", ModDependency.Type.REQUIRED, ""), info.getDependency("anything"));
        assertEquals(ModDependency.Type.RECOMMENDED, info.getDependency("recommended").type());
        assertEquals(ModDependency.Type.OPTIONAL, info.getDependency("suggested").type());
        assertEquals(ModDependency.Type.DISCOURAGED, info.getDependency("conflicting").type());
        assertEquals(new ModDependency("broken", ModDependency.Type.INCOMPATIBLE, "<1.0 || >=2.0"), info.getDependency("broken"));
        assertNull(info.getDependency("unknown"));
    }

    @Test
    void missingValuesAreEmpty() throws ParseMetadataException {
        ModInfo info = FabricModInfoFactory.create(createMod("{\"schemaVersion\": 1, \"id\": \"minimal\", \"version\": \"1.0.0\"}", null));
        assertEquals(new ModInfo("minimal", "minimal", "1.0.0", "", List.of(), "", "", Map.of(), null, ModSide.BOTH, List.of(), null), info);
        assertNull(info.homepage());
    }

    private static ModContainer createMod(String metadataJson, ModContainer parent) throws ParseMetadataException {
        ByteArrayInputStream input = new ByteArrayInputStream(metadataJson.getBytes(StandardCharsets.UTF_8));
        ModMetadata metadata = ModMetadataParser.parseMetadata(input, "test", List.of(), new VersionOverrides(), new DependencyOverrides(Path.of("does-not-exist")), false);
        return new TestModContainer(metadata, parent);
    }

    private record TestModContainer(ModMetadata metadata, ModContainer parent) implements ModContainer {

        @Override
        public ModMetadata getMetadata() {
            return this.metadata;
        }

        @Override
        public Optional<ModContainer> getContainingMod() {
            return Optional.ofNullable(this.parent);
        }

        @Override
        public List<Path> getRootPaths() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ModOrigin getOrigin() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Collection<ModContainer> getContainedMods() {
            throw new UnsupportedOperationException();
        }

        @Override
        @Deprecated
        public Path getRootPath() {
            throw new UnsupportedOperationException();
        }

        @Override
        @Deprecated
        public Path getPath(String file) {
            throw new UnsupportedOperationException();
        }

    }

}
