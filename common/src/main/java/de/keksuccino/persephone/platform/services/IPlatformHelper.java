package de.keksuccino.persephone.platform.services;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.platform.mod.ModInfo;
import de.keksuccino.persephone.text.VersionUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

public interface IPlatformHelper {

    /**
     * Gets the name of the current platform
     *
     * @return The name of the current platform.
     */
    String getPlatformName();

    String getPlatformDisplayName();

    /** Get the version of the mod loader itself, so the one of Fabric Loader, not the one of Fabric API. **/
    String getLoaderVersion();

    /**
     * Checks if a mod with the given id is loaded.
     *
     * @param modId The mod to check if it is loaded.
     * @return True if the mod is loaded, false otherwise.
     */
    boolean isModLoaded(String modId);

    /** Get the version of a mod, or {@code 0.0.0} if it isn't loaded. **/
    String getModVersion(String modId);

    /** If the mod is loaded and has the given version or a newer one. Compares them with {@link VersionUtils}. **/
    default boolean isModVersionAtLeast(String modId, String minimumVersion) {
        return this.isModLoaded(modId) && VersionUtils.isAtLeast(this.getModVersion(modId), minimumVersion);
    }

    /** A list with mod IDs of all loaded mods. **/
    List<String> getLoadedModIds();

    /** All loaded mods, also Minecraft, the mod loader, and libraries inside of other mods. The list never changes, so it is safe to call this often. **/
    @NotNull
    List<ModInfo> getLoadedMods();

    /** Get a loaded mod, or NULL if it isn't loaded. On Fabric, the ID can also be an alias of the mod, so the returned mod can have a different one. **/
    @Nullable
    ModInfo getLoadedMod(@NotNull String modId);

    /**
     * Opens a file inside of the JAR of a mod, or inside of its folders in a development environment.
     *
     * @param path relative to the root of the mod file, with {@code /} as separator
     * @return The unbuffered content, which the caller has to close, or NULL if the mod isn't loaded or doesn't have the file.
     */
    @Nullable
    InputStream openModFile(@NotNull String modId, @NotNull String path) throws IOException;

    /**
     * Lists all files in a folder inside of the JAR of a mod, also the ones in subfolders. This is slow for big folders.
     *
     * @param folder relative to the root of the mod file, with {@code /} as separator. Empty for all files of the mod.
     * @return The sorted paths for {@link #openModFile}. Empty if the mod isn't loaded or doesn't have the folder.
     */
    @NotNull
    List<String> listModFiles(@NotNull String modId, @NotNull String folder) throws IOException;

    /**
     * Check if the game is currently in a development environment.
     *
     * @return True if in a development environment, false otherwise.
     */
    boolean isDevelopmentEnvironment();

    /** If the mod is loaded client-side. **/
    boolean isOnClient();

    /** Get the directory the game or server runs in. Also works before Minecraft is set up. **/
    Path getGameDirectory();

    /** Get the directory for the config files of mods. Also works before Minecraft is set up. **/
    Path getConfigDirectory();

    /** Get the key of a {@link KeyMapping}. **/
    InputConstants.Key getKeyMappingKey(KeyMapping keyMapping);

    /** If the user also has to hold a modifier like Control to trigger a {@link KeyMapping}. Only NeoForge supports that, so this is always false on Fabric. **/
    boolean hasKeyModifier(KeyMapping keyMapping);

    /** Set the key of a {@link KeyMapping}, clearing platform-specific modifier state. **/
    void setKeyMappingKey(KeyMapping keyMapping, InputConstants.Key key);

    /**
     * Set the key of a {@link KeyMapping} to a text that {@link KeyMapping#saveString()} returned. It can contain a key modifier like {@code key.keyboard.g:CONTROL}, which only NeoForge supports,
     * so Fabric ignores it. Like with all changes of keys, {@link KeyMapping#resetMapping()} has to get called afterwards.
     *
     * @throws IllegalArgumentException if there is no such key
     */
    void setKeyMappingFromString(KeyMapping keyMapping, String savedKey);

    /** Get the innermost active scissor, or NULL if there is none. **/
    @Nullable
    ScreenRectangle getActiveScissor(@NotNull GuiGraphicsExtractor graphics);

    /**
     * Gets the name of the environment type as a string.
     *
     * @return The name of the environment type.
     */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }

}