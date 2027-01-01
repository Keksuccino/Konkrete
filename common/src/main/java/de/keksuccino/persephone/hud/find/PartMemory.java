package de.keksuccino.persephone.hud.find;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import de.keksuccino.persephone.file.FileUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Remembers the parts of all mods in a file, so they still have the same IDs after a restart.
 *
 * <p>It only contains names of code and IDs. <b>Never add anything that comes from the content of the HUD</b>, like texts, because that could be private.</p>
 */
final class PartMemory {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path file;
    private final Function<? super String, String> versionOf;
    /** Also has mods that aren't installed right now. */
    private final Map<String, ModParts> mods = new TreeMap<>();
    /** What is in the file right now. */
    @Nullable
    private String savedJson;

    PartMemory(@NotNull Path file, @NotNull Function<? super String, String> versionOf) {
        this.file = file;
        this.versionOf = versionOf;
    }

    @NotNull
    ModParts get(@NotNull String modId) {
        return this.mods.computeIfAbsent(modId, key -> new ModParts(key, this.versionOf.apply(key)));
    }

    /**
     * See {@link PartFinder#getKnownParts}.
     */
    @NotNull
    List<FoundPart> getKnownParts(@NotNull Predicate<? super String> isInstalled) {
        List<FoundPart> parts = new ArrayList<>();
        this.mods.forEach((modId, mod) -> {
            if (isInstalled.test(modId)) for (PartRecord record : mod.records) if (mod.isCurrent(record)) parts.add(new FoundPart(modId, record, null));
        });
        return parts;
    }

    /**
     * Returns NULL if the mod never drew anything that had to be found.
     */
    @Nullable
    ModParts getIfKnown(@NotNull String modId) {
        return this.mods.get(modId);
    }

    /**
     * True if a part with this ID still exists, no matter if it's there right now.
     */
    boolean contains(@NotNull String partId) {
        ModParts mod = this.mods.get(partId.substring(0, partId.indexOf(':')));
        return (mod != null) && mod.records.stream().anyMatch(record -> record.id.equals(partId));
    }

    void load() throws IOException {
        if (!Files.exists(this.file)) return;
        String json = FileUtils.readText(this.file);
        SavedFile saved;
        try {
            saved = GSON.fromJson(json, SavedFile.class);
        } catch (JsonParseException ex) {
            throw new IOException("This is no valid file with HUD parts: " + this.file, ex);
        }
        if ((saved == null) || (saved.mods == null)) return;
        saved.mods.forEach((modId, mod) -> {
            if (mod != null) this.mods.put(modId, mod.toModParts(modId, this.versionOf.apply(modId)));
        });
        this.savedJson = json;
    }

    /**
     * Does nothing if there is nothing new.
     */
    void save() throws IOException {
        Map<String, SavedMod> savedMods = new TreeMap<>();
        this.mods.forEach((modId, mod) -> savedMods.put(modId, SavedMod.of(mod)));
        String json = GSON.toJson(new SavedFile(savedMods));
        if (json.equals(this.savedJson)) return;
        FileUtils.writeTextWithoutWaiting(this.file, json);
        this.savedJson = json;
    }

    private record SavedFile(@Nullable Map<String, SavedMod> mods) {
    }

    private record SavedMod(@Nullable List<SavedPart> parts, @Nullable Set<String> ambiguousClasses) {

        @NotNull
        private static SavedMod of(@NotNull ModParts mod) {
            List<SavedPart> parts = new ArrayList<>();
            for (PartRecord record : mod.records) parts.add(new SavedPart(record.id, (record.parent != null) ? record.parent.id : null, record.kind, record.keys, record.version));
            return new SavedMod(parts, mod.ambiguousClasses);
        }

        /**
         * Somebody could have edited the file, so this leaves out everything that isn't complete.
         */
        @NotNull
        private ModParts toModParts(@NotNull String modId, @NotNull String version) {
            ModParts mod = new ModParts(modId, version);
            if (this.ambiguousClasses != null) for (String type : this.ambiguousClasses) if (type != null) mod.ambiguousClasses.add(type);
            if (this.parts == null) return mod;
            Map<String, PartRecord> records = new TreeMap<>();
            for (SavedPart part : this.parts) {
                if ((part == null) || (part.id == null) || (part.kind == null) || (part.version == null) || (part.keys == null) || part.keys.isEmpty() || part.keys.contains(null) || records.containsKey(part.id)) continue;
                // A part always comes after the one it belongs to, so there can't be a circle
                PartRecord parent = (part.parent != null) ? records.get(part.parent) : null;
                if ((parent == null) != (part.kind == PartRecord.Kind.HOST)) continue;
                PartRecord record = new PartRecord(part.kind, part.keys, part.id, parent, part.version);
                records.put(part.id, record);
                mod.records.add(record);
            }
            return mod;
        }

    }

    private record SavedPart(@Nullable String id, @Nullable String parent, @Nullable PartRecord.Kind kind, @Nullable Set<String> keys, @Nullable String version) {
    }

}
