package de.keksuccino.persephone.platform;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.platform.mod.ModInfo;
import de.keksuccino.persephone.platform.services.IPlatformHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.jarcontents.JarContents;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

public class NeoForgePlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {
        return "neoforge";
    }

    @Override
    public String getPlatformDisplayName() {
        return "NeoForge";
    }

    @Override
    public String getLoaderVersion() {
        return this.getModVersion("neoforge");
    }

    @Override
    public boolean isModLoaded(String modId) {
        return getModList().getModFileById(modId) != null;
    }

    @Override
    public String getModVersion(String modId) {
        ModInfo mod = this.getLoadedMod(modId);
        return (mod != null) ? mod.version() : "0.0.0";
    }

    @Override
    public List<String> getLoadedModIds() {
        return this.getLoadedMods().stream().map(ModInfo::id).toList();
    }

    @Override
    public @NotNull List<ModInfo> getLoadedMods() {
        return LoadedMods.LIST;
    }

    @Override
    public @Nullable ModInfo getLoadedMod(@NotNull String modId) {
        return LoadedMods.BY_ID.get(modId);
    }

    @Override
    public @Nullable InputStream openModFile(@NotNull String modId, @NotNull String path) throws IOException {
        JarContents contents = getModContents(modId);
        return ((contents != null) && contents.containsFile(path)) ? contents.openFile(path) : null;
    }

    @Override
    public @NotNull List<String> listModFiles(@NotNull String modId, @NotNull String folder) throws IOException {
        JarContents contents = getModContents(modId);
        if (contents == null) return List.of();
        Set<String> files = new TreeSet<>();
        try {
            contents.visitContent(folder, (path, resource) -> files.add(path));
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
        return List.copyOf(files);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.getCurrent().isProduction();
    }

    @Override
    public boolean isOnClient() {
        return FMLEnvironment.getDist() == Dist.CLIENT;
    }

    @Override
    public Path getGameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path getConfigDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public InputConstants.Key getKeyMappingKey(KeyMapping keyMapping) {
        return keyMapping.getKey();
    }

    @Override
    public boolean hasKeyModifier(KeyMapping keyMapping) {
        return keyMapping.getKeyModifier() != net.neoforged.neoforge.client.settings.KeyModifier.NONE;
    }

    @Override
    public void setKeyMappingKey(KeyMapping keyMapping, InputConstants.Key key) {
        keyMapping.setKeyModifierAndCode(KeyModifier.NONE, key);
    }

    @Override
    public void setKeyMappingFromString(KeyMapping keyMapping, String savedKey) {
        int modifierStart = savedKey.indexOf(':');
        if (modifierStart >= 0) {
            keyMapping.setKeyModifierAndCode(KeyModifier.valueFromString(savedKey.substring(modifierStart + 1)), InputConstants.getKey(savedKey.substring(0, modifierStart)));
        } else {
            keyMapping.setKeyModifierAndCode(KeyModifier.NONE, InputConstants.getKey(savedKey));
        }
    }

    @Override
    public @Nullable ScreenRectangle getActiveScissor(@NotNull GuiGraphicsExtractor graphics) {
        return graphics.peekScissorStack();
    }

    /**
     * In contrast to {@link net.neoforged.fml.ModList}, this one already exists when mixins get applied.
     */
    @NotNull
    private static LoadingModList getModList() {
        return FMLLoader.getCurrent().getLoadingModList();
    }

    @Nullable
    private static JarContents getModContents(@NotNull String modId) {
        ModFileInfo file = getModList().getModFileById(modId);
        return (file != null) ? file.getFile().getContents() : null;
    }

    /**
     * Gets created on first use. NeoForge knows all mods before the first code of a mod runs, so the list is always complete.
     */
    private static final class LoadedMods {

        private static final List<ModInfo> LIST = getModList().getMods().stream().map(NeoForgeModInfoFactory::create).toList();
        private static final Map<String, ModInfo> BY_ID = LIST.stream().collect(Collectors.toUnmodifiableMap(ModInfo::id, Function.identity()));

    }

}
