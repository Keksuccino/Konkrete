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

/**
 * Tells everything about the mod loader, the loaded mods and the directories of the game, in the same way on Fabric and NeoForge. Reachable through
 * {@link de.keksuccino.persephone.platform.Services#PLATFORM}.
 *
 * <p>Works on clients and dedicated servers. Only the methods for keybinds and scissors need the client.</p>
 */
public interface IPlatformHelper {

    /**
     * Gets the ID of the mod loader, for example to check which one it is. Use {@link #getPlatformDisplayName()} to show it to users.
     *
     * @return {@code fabric} or {@code neoforge}.
     */
    String getPlatformName();

    /**
     * Gets the name of the mod loader for users.
     *
     * @return {@code Fabric} or {@code NeoForge}.
     */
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

    /**
     * Checks if this is the normal game and not a dedicated server, so client classes like {@link net.minecraft.client.Minecraft} exist.
     *
     * <p><b>Never use this to find out if code runs for the client or for the server.</b> It's also true in the server thread of singleplayer worlds. Use
     * {@link net.minecraft.world.level.Level#isClientSide()} for that.</p>
     */
    boolean isOnClient();

    /** Get the directory the game or server runs in. Also works before Minecraft is set up. **/
    Path getGameDirectory();

    /** Get the directory for the config files of mods. Also works before Minecraft is set up. **/
    Path getConfigDirectory();

    /** Get the key or mouse button of a {@link KeyMapping}, or {@link InputConstants#UNKNOWN} if it has none. **/
    InputConstants.Key getKeyMappingKey(KeyMapping keyMapping);

    /** If the user also has to hold a modifier like Control to trigger a {@link KeyMapping}. Only NeoForge supports that, so this is always false on Fabric. **/
    boolean hasKeyModifier(KeyMapping keyMapping);

    /**
     * Only changes the key of a {@link KeyMapping} and removes its key modifier, which only NeoForge has. Mods should use
     * {@link de.keksuccino.persephone.input.KeyMappings#setKey(KeyMapping, InputConstants.Key)}, which also does the rest.
     *
     * <p>After this, the old key still triggers the keybind until {@link KeyMapping#resetMapping()} gets called, and the change is gone after a restart if nobody saves the options of the game.</p>
     */
    void setKeyMappingKey(KeyMapping keyMapping, InputConstants.Key key);

    /**
     * Set the key of a {@link KeyMapping} to a text that {@link KeyMapping#saveString()} returned. It can contain a key modifier like {@code key.keyboard.g:CONTROL}, which only NeoForge supports,
     * so Fabric ignores it. Like with all changes of keys, {@link KeyMapping#resetMapping()} has to get called afterwards.
     *
     * @throws IllegalArgumentException if there is no such key
     */
    void setKeyMappingFromString(KeyMapping keyMapping, String savedKey);

    /**
     * Get the innermost active scissor, or NULL if there is none. {@link de.keksuccino.persephone.rendering.GuiElements#getScissor(GuiGraphicsExtractor)} does the same.
     *
     * <p>The rectangle is in the GUI units of the whole screen, no matter which pose is active, and the scissors around it already are part of it. Always pass on the returned object itself. In
     * rotated poses, it also knows the real shape of the scissor, which its coordinates don't tell.</p>
     */
    @Nullable
    ScreenRectangle getActiveScissor(@NotNull GuiGraphicsExtractor graphics);

    /**
     * Gets the name of the environment that the game runs in, see {@link #isDevelopmentEnvironment()}.
     *
     * @return {@code development} or {@code production}.
     */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }

}