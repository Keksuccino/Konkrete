package de.keksuccino.persephone.hud.weave;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.impl.ModContainerImpl;
import net.fabricmc.loader.impl.util.UrlUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Knows which mod every class is from on Fabric.
 */
public final class FabricModSources implements ModSources {

    /** These are mods for Fabric Loader, but have no HUD. */
    private static final Set<String> NO_MODS = Set.of("minecraft", "java", "fabricloader", "mixinextras");

    private final Map<String, ModContainer> mods = new LinkedHashMap<>();
    private final Map<Path, String> modsByRoot = new HashMap<>();
    private final ModDependencies dependencies = new ModDependencies();

    public FabricModSources() {
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            this.mods.put(id, mod);
            for (Path root : getCodeRoots(mod)) this.modsByRoot.put(normalize(root), id);
            for (ModDependency dependency : mod.getMetadata().getDependencies()) if (dependency.getKind().isPositive()) this.dependencies.add(id, dependency.getModId());
            for (ModContainer containedMod : mod.getContainedMods()) this.dependencies.add(id, containedMod.getMetadata().getId());
        }
    }

    /**
     * The normal roots of a mod inside of another one are on a virtual file system, but the classes get loaded from an extracted copy. Only the internal class of the loader knows where it is.
     */
    @NotNull
    private static List<Path> getCodeRoots(@NotNull ModContainer mod) {
        try {
            if (mod instanceof ModContainerImpl container) return container.getCodeSourcePaths();
        } catch (LinkageError ex) {
            // Another version of the loader
        }
        return mod.getRootPaths();
    }

    @NotNull
    private static Path normalize(@NotNull Path path) {
        return path.toAbsolutePath().normalize();
    }

    @Override
    @NotNull
    public String getModOfClass(@NotNull String internalName) {
        String file = internalName + ".class";
        URL url = FabricModSources.class.getClassLoader().getResource(file);
        if (url == null) return UNKNOWN_MOD;
        try {
            return this.modsByRoot.getOrDefault(normalize(UrlUtil.getCodeSource(url, file)), UNKNOWN_MOD);
        } catch (Exception | LinkageError ex) {
            return UNKNOWN_MOD;
        }
    }

    @Override
    @Nullable
    public InputStream openClass(@NotNull String internalName) {
        return NO_MODS.contains(this.getModOfClass(internalName)) ? null : FabricModSources.class.getClassLoader().getResourceAsStream(internalName + ".class");
    }

    @Override
    @NotNull
    public Collection<String> getModIds() {
        return this.mods.keySet().stream().filter(id -> !NO_MODS.contains(id)).toList();
    }

    @Override
    public boolean needs(@NotNull String modId, @NotNull String otherModId) {
        return this.dependencies.needs(modId, otherModId);
    }

    @Override
    @NotNull
    public Collection<Path> getClassRoots() {
        return this.modsByRoot.entrySet().stream().filter(entry -> !NO_MODS.contains(entry.getValue())).map(Map.Entry::getKey).toList();
    }

    @Override
    @Nullable
    public InputStream openFile(@NotNull String modId, @NotNull String path) throws IOException {
        ModContainer mod = this.mods.get(modId);
        Path file = (mod != null) ? mod.findPath(path).orElse(null) : null;
        return (file != null) ? Files.newInputStream(file) : null;
    }

    @Override
    @NotNull
    public Path getConfigDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    @NotNull
    public Path getGameDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public void startTransforming() {
        FabricClassHook.install();
    }

}
