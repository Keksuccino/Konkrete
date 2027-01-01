package de.keksuccino.persephone.hud.file;

import de.keksuccino.persephone.hud.weave.ModSources;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The HUD files of all installed mods. They have to be there before the first class of a mod gets loaded, so resource packs can't contain them.
 */
@ApiStatus.Internal
public final class HudFiles {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String PERSEPHONE = "persephone";

    private final Map<String, HudFile> files = new HashMap<>();
    private final Map<String, HudFilePart> partsByLayer = new HashMap<>();
    /** By the name of the method, because most methods of most mods aren't in any file, so this finds that out as fast as possible. */
    private final Map<String, List<DrawnPart>> partsByMethod = new HashMap<>();
    @Nullable
    private ModClasses classes;

    /** Without any files. */
    public HudFiles() {
    }

    /**
     * Searches the files of all mods. Problems end up in the log and never throw something.
     */
    public HudFiles(@NotNull ModSources mods) {
        this.classes = new ModClasses(mods);
        List<String> describers = mods.getModIds().stream().filter(id -> id.equals(PERSEPHONE) || mods.needs(id, PERSEPHONE)).toList();
        for (String modId : mods.getModIds()) {
            HudFileProblems problems = new HudFileProblems();
            String location = modId;
            try (Source source = findFile(mods, modId, describers)) {
                if (source == null) continue;
                location = source.location;
                HudFile file = HudFileReader.read(modId, location, new InputStreamReader(source.content, StandardCharsets.UTF_8), problems);
                if (file != null) this.add(new HudFileChecker(this.classes, problems).check(file));
            } catch (IOException | RuntimeException ex) {
                LOGGER.error("[PERSEPHONE] Failed to read the HUD file of '{}' ({})!", modId, location, ex);
            }
            String message = problems.createMessage(modId, location);
            if (message != null) LOGGER.warn("[PERSEPHONE] {}", message);
        }
        if (!this.files.isEmpty()) LOGGER.info("[PERSEPHONE] Found HUD files for these mods: {}", String.join(", ", this.files.keySet()));
    }

    /**
     * Files of the user win over the one of the mod itself, and that one wins over descriptions in other mods.
     */
    @Nullable
    private static Source findFile(@NotNull ModSources mods, @NotNull String modId, @NotNull List<String> describers) throws IOException {
        Path override = mods.getConfigDirectory().resolve(PERSEPHONE).resolve("hud").resolve(modId + ".json");
        if (Files.isRegularFile(override)) return new Source(override.toString(), Files.newInputStream(override));
        String path = "assets/" + modId + "/persephone/hud.json";
        InputStream content = mods.openFile(modId, path);
        if (content != null) return new Source(path, content);
        for (String describer : describers) {
            path = "assets/" + describer + "/persephone/hud/" + modId + ".json";
            content = mods.openFile(describer, path);
            if (content != null) return new Source(path, content);
        }
        return null;
    }

    private void add(@NotNull HudFile file) {
        this.files.put(file.modId(), file);
        for (HudFilePart part : file.parts()) {
            for (String layer : part.layers()) this.partsByLayer.putIfAbsent(layer, part);
            for (MethodReference method : part.methods()) this.partsByMethod.computeIfAbsent(method.method(), key -> new ArrayList<>()).add(new DrawnPart(method, part));
        }
    }

    @NotNull
    public Collection<HudFile> getAll() {
        return this.files.values();
    }

    /**
     * Returns the names of all classes that have one of the methods, with slashes.
     */
    @NotNull
    public Collection<String> getClassNames() {
        return this.partsByMethod.values().stream().flatMap(List::stream).map(drawn -> drawn.method.className().replace('.', '/')).distinct().toList();
    }

    /**
     * Returns the part that a method draws. Also works if the file only names the method of a super class or interface, and uses the most specific one if there is more than one.
     *
     * @param className with dots
     */
    @Nullable
    public HudFilePart getPartOfMethod(@NotNull String className, @NotNull String method, @NotNull String descriptor) {
        List<DrawnPart> candidates = this.partsByMethod.get(method);
        if (candidates == null) return null;
        HudFilePart best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (DrawnPart candidate : candidates) {
            if (!candidate.method.matches(method, descriptor)) continue;
            int distance = this.classes.getDistance(className, candidate.method.className());
            if ((distance < 0) || (distance >= bestDistance)) continue;
            best = candidate.part;
            bestDistance = distance;
        }
        return best;
    }

    /**
     * Returns the part that a HUD layer draws.
     */
    @Nullable
    public HudFilePart getPartOfLayer(@NotNull String layerId) {
        return this.partsByLayer.get(layerId);
    }

    private record DrawnPart(@NotNull MethodReference method, @NotNull HudFilePart part) {
    }

    private record Source(@NotNull String location, @NotNull InputStream content) implements AutoCloseable {

        @Override
        public void close() throws IOException {
            this.content.close();
        }

    }

}
