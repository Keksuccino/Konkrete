package de.keksuccino.persephone.placeholder.placeholders.client;

import de.keksuccino.persephone.file.FileFinder;
import de.keksuccino.persephone.file.MinecraftDirectories;
import de.keksuccino.persephone.placeholder.DeserializedPlaceholderString;
import de.keksuccino.persephone.placeholder.PlaceholderAvailability;
import de.keksuccino.persephone.placeholder.placeholders.BuiltInPlaceholder;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.registry.Category;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How many mods there are in total, which includes the ones that didn't get loaded.
 */
public final class TotalModsPlaceholder extends BuiltInPlaceholder {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Minecraft and the mod loader count as loaded mods too, but have no file in the directory. */
    private static final int MODS_WITHOUT_FILE = 2;

    public TotalModsPlaceholder() {
        super("total_mods", Category.SYSTEM, PlaceholderAvailability.EVERYWHERE);
        this.withLegacyIdentifiers("totalmods");
    }

    @Override
    @NotNull
    public String getReplacementFor(@NotNull DeserializedPlaceholderString dps) {
        return TotalCount.TEXT;
    }

    static int count(@NotNull Path modsDirectory, int loadedMods) {
        if (!Files.isDirectory(modsDirectory)) return loadedMods;
        try {
            return Math.max(loadedMods, FileFinder.listFiles(modsDirectory, "jar").size() + MODS_WITHOUT_FILE);
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to count the files in the mods directory!", ex);
            return loadedMods;
        }
    }

    /**
     * Gets counted on first use, and only once, because the mods can't change while the game runs.
     */
    private static final class TotalCount {

        private static final String TEXT = Integer.toString(count(MinecraftDirectories.getGameDirectory().resolve("mods"), Services.PLATFORM.getLoadedMods().size()));

    }

}
