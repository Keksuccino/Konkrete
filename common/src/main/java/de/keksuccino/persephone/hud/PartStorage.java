package de.keksuccino.persephone.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Remembers in a file which parts there were and where they were. So HUD editors can show everything right after the start of the game, also things that are only there sometimes.
 *
 * <p>The file only contains IDs and numbers. <b>Never add anything that comes from the content of the HUD</b>, like texts, because that could be private.</p>
 */
final class PartStorage {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** When something new shows up, more new things follow most of the time. */
    private static final long SAVE_DELAY = 5000L;

    /** TRUE if there is something that has to get saved also if the game crashes. Parts can get created in every thread. */
    private static volatile boolean news;
    private static long newsTime;
    @Nullable
    private static String savedJson;
    /** The new ID for every old one. */
    private static final Map<String, String> RENAMED_PARTS = new TreeMap<>();

    private PartStorage() {
    }

    @NotNull
    private static Path getFile() {
        return PersephoneDirectories.getDataDirectory().resolve("hud_places.json");
    }

    /**
     * Has to get called after all other parts got created.
     */
    static void load() {
        try {
            if (Files.exists(getFile())) read(FileUtils.readText(getFile()));
        } catch (IOException | JsonParseException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read where the parts of the HUD were!", ex);
        }
        news = false;
        ClientHooks.onShutdown(PartStorage::save);
    }

    private static void read(@NotNull String json) {
        SavedFile file = GSON.fromJson(json, SavedFile.class);
        if (file == null) return;
        if (file.renamed != null) file.renamed.forEach((name, newName) -> {
            Identifier oldId = Identifier.tryParse(name);
            Identifier newId = (newName != null) ? Identifier.tryParse(newName) : null;
            if ((oldId == null) || (newId == null)) return;
            PartRegistry.rename(oldId, newId);
            addRenamed(oldId, newId);
        });
        if (file.parts != null) file.parts.forEach((name, saved) -> {
            Identifier id = Identifier.tryParse(name);
            if ((id == null) || (saved == null)) return;
            HudPart part = PartRegistry.get(id);
            if (!part.exists() && !VanillaLists.createKnown(id) && !HudFileParts.createKnown(id)) return;
            if (Boolean.TRUE.equals(saved.independent)) GuessedParts.makeIndependent(part);
            if ((saved.place != null) && saved.place.isValid()) part.state.setPlace(saved.place);
        });
        savedJson = json;
    }

    static void addRenamed(@NotNull Identifier oldId, @NotNull Identifier newId) {
        RENAMED_PARTS.put(oldId.toString(), newId.toString());
    }

    /**
     * Makes sure that everything gets saved soon.
     */
    static void onNews() {
        news = true;
    }

    /**
     * @param time in milliseconds
     */
    static void update(long time) {
        if (!news) {
            newsTime = time;
        } else if ((time - newsTime) > SAVE_DELAY) {
            save();
        }
    }

    private static void save() {
        news = false;
        GuessedParts.replaceOldIds();
        GuessedParts.save();
        Map<String, SavedPart> parts = new TreeMap<>();
        for (HudPart part : PartRegistry.getAll()) {
            PartPlace place = part.state.getPlace();
            if ((place != null) || part.state.independent) parts.put(part.getId().toString(), new SavedPart(place, part.state.independent ? true : null));
        }
        String json = GSON.toJson(new SavedFile(parts, RENAMED_PARTS));
        if (json.equals(savedJson)) return;
        try {
            FileUtils.writeTextWithoutWaiting(getFile(), json);
            savedJson = json;
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to save where the parts of the HUD are!", ex);
        }
    }

    private record SavedFile(@Nullable Map<String, SavedPart> parts, @Nullable Map<String, String> renamed) {
    }

    /**
     * @param independent see {@link PartState#independent}. NULL instead of FALSE, which keeps the file small.
     */
    private record SavedPart(@Nullable PartPlace place, @Nullable Boolean independent) {
    }

}
