package de.keksuccino.persephone.hud.weave;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Knows which mod every class is from on NeoForge. Every mod file is an own module there, and two modules can never have the same package, so the package of a class is enough.
 */
public final class NeoForgeModSources implements ModSources {

    /** These are mods for NeoForge, but have no HUD of their own. */
    private static final Set<String> NO_MODS = Set.of("minecraft", "neoforge");
    private static final Set<IModInfo.DependencyType> NEEDED = Set.of(IModInfo.DependencyType.REQUIRED, IModInfo.DependencyType.OPTIONAL);

    private final Map<String, IModFile> mods = new LinkedHashMap<>();
    private final Map<String, IModFile> filesByPackage = new HashMap<>();
    private final Map<IModFile, String> modsByFile = new HashMap<>();
    private final List<Path> classRoots = new ArrayList<>();
    private final ModDependencies dependencies = new ModDependencies();

    public NeoForgeModSources() {
        for (IModFile file : FMLLoader.getCurrent().getLoadingModList().getAllModFiles()) {
            List<IModInfo> infos = file.getModInfos();
            // Files of libraries have no mod in them
            String id = infos.isEmpty() ? file.getId() : infos.getFirst().getModId();
            this.modsByFile.put(file, id);
            for (IModInfo info : infos) {
                this.mods.put(info.getModId(), file);
                for (IModInfo.ModVersion dependency : info.getDependencies()) if (NEEDED.contains(dependency.getType())) this.dependencies.add(info.getModId(), dependency.getModId());
            }
            IModFile container = file.getDiscoveryAttributes().parent();
            if (container != null) this.dependencies.add(container.getId(), id);
            if (infos.isEmpty()) this.mods.putIfAbsent(id, file);
            if (file instanceof ModFile modFile) for (String name : modFile.getModuleDescriptor().packages()) this.filesByPackage.put(name, file);
            if (!NO_MODS.contains(id)) this.classRoots.addAll(file.getContents().getContentRoots());
        }
    }

    @Override
    @NotNull
    public String getModOfClass(@NotNull String internalName) {
        IModFile file = this.getFile(internalName);
        return (file != null) ? this.modsByFile.get(file) : UNKNOWN_MOD;
    }

    @Override
    @Nullable
    public InputStream openClass(@NotNull String internalName) throws IOException {
        IModFile file = this.getFile(internalName);
        return ((file != null) && !NO_MODS.contains(this.modsByFile.get(file))) ? file.getContents().openFile(internalName + ".class") : null;
    }

    @Nullable
    private IModFile getFile(@NotNull String internalName) {
        int end = internalName.lastIndexOf('/');
        return (end > 0) ? this.filesByPackage.get(internalName.substring(0, end).replace('/', '.')) : null;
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
        return List.copyOf(this.classRoots);
    }

    @Override
    @Nullable
    public InputStream openFile(@NotNull String modId, @NotNull String path) throws IOException {
        IModFile file = this.mods.get(modId);
        return (file != null) ? file.getContents().openFile(path) : null;
    }

    @Override
    @NotNull
    public Path getConfigDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    @NotNull
    public Path getGameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    /** Nothing to do, because NeoForge already passes all classes to the {@link HudClassProcessor}. */
    @Override
    public void startTransforming() {
    }

}
