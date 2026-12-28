package de.keksuccino.persephone.platform;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinKeyMapping;
import de.keksuccino.persephone.platform.mod.ModInfo;
import de.keksuccino.persephone.platform.services.IPlatformHelper;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class FabricPlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {
        return "fabric";
    }

    @Override
    public String getPlatformDisplayName() {
        return "Fabric";
    }

    @Override
    public String getLoaderVersion() {
        return this.getModVersion("fabricloader");
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public String getModVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0.0.0");
    }

    @Override
    public List<String> getLoadedModIds() {
        return FabricLoader.getInstance().getAllMods().stream().map(mod -> mod.getMetadata().getId()).toList();
    }

    @Override
    public @NotNull List<ModInfo> getLoadedMods() {
        return LoadedMods.LIST;
    }

    @Override
    public @Nullable ModInfo getLoadedMod(@NotNull String modId) {
        // Fabric also finds mods by their aliases
        return FabricLoader.getInstance().getModContainer(modId).map(mod -> LoadedMods.BY_ID.get(mod.getMetadata().getId())).orElse(null);
    }

    @Override
    public @Nullable InputStream openModFile(@NotNull String modId, @NotNull String path) throws IOException {
        Path file = FabricLoader.getInstance().getModContainer(modId).flatMap(mod -> mod.findPath(path)).orElse(null);
        return ((file != null) && Files.isRegularFile(file)) ? Files.newInputStream(file) : null;
    }

    @Override
    public @NotNull List<String> listModFiles(@NotNull String modId, @NotNull String folder) throws IOException {
        ModContainer mod = FabricLoader.getInstance().getModContainer(modId).orElse(null);
        if (mod == null) return List.of();
        // Mods can have multiple roots in a development environment, which can contain the same file
        Set<String> files = new TreeSet<>();
        for (Path root : mod.getRootPaths()) {
            String separator = root.getFileSystem().getSeparator();
            Path start = root.resolve(folder.replace("/", separator));
            if (!Files.isDirectory(start)) continue;
            try (Stream<Path> paths = Files.walk(start)) {
                paths.filter(Files::isRegularFile).forEach(path -> files.add(root.relativize(path).toString().replace(separator, "/")));
            } catch (UncheckedIOException ex) {
                throw ex.getCause();
            }
        }
        return List.copyOf(files);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public boolean isOnClient() {
        return (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT);
    }

    @Override
    public Path getGameDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path getConfigDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public InputConstants.Key getKeyMappingKey(KeyMapping keyMapping) {
        return ((AccessorMixinKeyMapping) keyMapping).get_key_Persephone();
    }

    @Override
    public boolean hasKeyModifier(KeyMapping keyMapping) {
        return false;
    }

    @Override
    public void setKeyMappingKey(KeyMapping keyMapping, InputConstants.Key key) {
        keyMapping.setKey(key);
    }

    @Override
    public void setKeyMappingFromString(KeyMapping keyMapping, String savedKey) {
        int modifierStart = savedKey.indexOf(':');
        keyMapping.setKey(InputConstants.getKey((modifierStart >= 0) ? savedKey.substring(0, modifierStart) : savedKey));
    }

    @Override
    public @Nullable ScreenRectangle getActiveScissor(@NotNull GuiGraphicsExtractor graphics) {
        // Fabric API makes the field accessible
        return graphics.scissorStack.peek();
    }

    /**
     * Gets created on first use. Fabric Loader knows all mods before the first code of a mod runs, so the list is always complete.
     */
    private static final class LoadedMods {

        private static final List<ModInfo> LIST = FabricLoader.getInstance().getAllMods().stream().map(FabricModInfoFactory::create).toList();
        private static final Map<String, ModInfo> BY_ID = LIST.stream().collect(Collectors.toUnmodifiableMap(ModInfo::id, Function.identity()));

    }

}
