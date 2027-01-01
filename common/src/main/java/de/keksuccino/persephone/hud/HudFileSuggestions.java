package de.keksuccino.persephone.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.keksuccino.persephone.file.FileUtils;
import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.hud.file.ObjectExpression;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Writes HUD files for mods that have none, while the {@link HudDebugView} is on. The developer of the mod only has to play until everything was visible once, give the parts better names, and copy the file into
 * {@code assets/<mod ID>/persephone/hud.json}.
 */
final class HudFileSuggestions {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String DIRECTORY = "hud_files";
    /** What tells apart many objects of the same class. Getters come first, because fields can have other names after an update. */
    private static final List<String> ID_EXPRESSIONS = List.of("this.getId()", "this.getID()", "this.id()", "this.getIdentifier()", "this.id", "this.identifier", "this.key", "this.getName()", "this.name");

    /** The content of the file of every mod, to only write it if it's different. */
    private static final Map<String, String> WRITTEN = new HashMap<>();

    private HudFileSuggestions() {
    }

    /**
     * Returns where the file of the mod is, relative to the game directory.
     *
     * @return NULL if there is none, because Persephone didn't have to guess anything.
     */
    @Nullable
    static String getFile(@NotNull String modId) {
        return WRITTEN.containsKey(modId) ? PersephoneDirectories.getDataDirectory().getFileName() + "/" + DIRECTORY + "/" + modId + ".json" : null;
    }

    /**
     * Returns the methods that draw the part, like they have to be in the HUD file.
     *
     * @return An empty list if it's a part of Minecraft.
     */
    @NotNull
    static List<String> findMethods(@NotNull HudPart part) {
        return findMethods(part, part.getDrawingModId());
    }

    /**
     * Writes the files of all mods where something is new.
     */
    static void update() {
        Map<String, List<HudPart>> partsByMod = new TreeMap<>();
        for (HudPart part : PartRegistry.getAll()) {
            boolean found = (part.getOrigin() == HudPart.Origin.GUESSED) || (part.getOrigin() == HudPart.Origin.HUD_LAYER);
            if (found && !part.state.codePaths.isEmpty()) partsByMod.computeIfAbsent(part.getDrawingModId(), key -> new ArrayList<>()).add(part);
        }
        partsByMod.forEach((modId, parts) -> {
            String content = GSON.toJson(createFile(modId, parts));
            if (content.equals(WRITTEN.get(modId))) return;
            Path file = PersephoneDirectories.getDataDirectory().resolve(DIRECTORY).resolve(modId + ".json");
            try {
                FileUtils.writeText(file, content);
                if (WRITTEN.put(modId, content) == null) LOGGER.info("[PERSEPHONE] Wrote a suggestion for the HUD file of '{}': {}", modId, file);
            } catch (IOException ex) {
                LOGGER.error("[PERSEPHONE] Failed to write a suggestion for the HUD file of '{}'!", modId, ex);
            }
        });
    }

    @NotNull
    private static JsonObject createFile(@NotNull String modId, @NotNull List<HudPart> parts) {
        Map<String, Set<HudPart>> partsByMethod = new LinkedHashMap<>();
        for (HudPart part : parts) for (TraceNode node : part.state.codePaths) for (TraceNode step : getSteps(node, modId)) partsByMethod.computeIfAbsent(getName(step), key -> new LinkedHashSet<>()).add(part);
        JsonObject entries = new JsonObject();
        Set<HudPart> open = new LinkedHashSet<>(parts);
        addLists(entries, partsByMethod, open, modId);
        Set<String> names = new HashSet<>();
        for (HudPart part : open) names.add(part.getId().toString());
        for (HudPart part : open) {
            List<String> methods = findMethods(part, modId);
            // If other parts get drawn in there too, the developer has to decide what belongs to which part
            methods.removeIf(method -> partsByMethod.get(method).size() > 1);
            if (!methods.isEmpty()) entries.add(part.getId().getPath(), createEntry(part, methods, names));
        }
        JsonObject file = new JsonObject();
        file.add("parts", entries);
        return file;
    }

    /**
     * Adds an entry for every method that draws many parts, one after another. Starts with the ones that draw the most of them.
     *
     * @param open all parts that still need an entry
     */
    private static void addLists(@NotNull JsonObject entries, @NotNull Map<String, Set<HudPart>> partsByMethod, @NotNull Set<HudPart> open, @NotNull String modId) {
        List<Map.Entry<String, Set<HudPart>>> methods = new ArrayList<>(partsByMethod.entrySet());
        // For the same number of parts, the order stays the same, so the outermost method wins
        methods.sort(Comparator.comparingInt(entry -> -entry.getValue().size()));
        for (Map.Entry<String, Set<HudPart>> method : methods) {
            if ((method.getValue().size() < 2) || !open.containsAll(method.getValue())) continue;
            String expression = findExpression(method.getValue(), method.getKey(), modId);
            if (expression == null) continue;
            open.removeAll(method.getValue());
            JsonObject entry = new JsonObject();
            entry.addProperty("drawn_by", method.getKey());
            entry.addProperty("one_per", expression);
            String name = method.getKey().substring(method.getKey().lastIndexOf('.') + 1, method.getKey().indexOf('#')).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            entries.add(entries.has("*") ? name + "/*" : "*", entry);
        }
    }

    /**
     * @param names the IDs of all parts that are in the file too
     */
    @NotNull
    private static JsonElement createEntry(@NotNull HudPart part, @NotNull List<String> methods, @NotNull Set<String> names) {
        HudPart parent = part.getParent();
        String parentId = (parent != null) ? parent.getId().toString() : null;
        boolean known = (parentId != null) && ((parent.getOrigin() == HudPart.Origin.VANILLA) || names.contains(parentId));
        JsonElement drawnBy = (methods.size() == 1) ? new JsonPrimitive(methods.getFirst()) : GSON.toJsonTree(methods);
        if (!known) return drawnBy;
        JsonObject entry = new JsonObject();
        entry.add("drawn_by", drawnBy);
        entry.addProperty("parent", parent.getModId().equals(part.getModId()) ? parent.getId().getPath() : parentId);
        return entry;
    }

    /**
     * Returns all methods of the mod that are on the path, from the outermost to the innermost one. Without lambdas, because their names can be different in every build.
     */
    @NotNull
    private static List<TraceNode> getSteps(@NotNull TraceNode node, @NotNull String modId) {
        List<TraceNode> steps = new ArrayList<>();
        for (TraceNode n = node; n != null; n = n.getParent()) {
            TraceMarker marker = n.getMarker();
            boolean method = (marker.kind() == TraceMarker.Kind.MOD) || (marker.kind() == TraceMarker.Kind.MIXIN);
            if (method && marker.modId().equals(modId) && !marker.method().contains("#")) steps.add(n);
        }
        return steps.reversed();
    }

    @NotNull
    private static String getName(@NotNull TraceNode node) {
        return node.getMarker().className() + "#" + node.getMarker().method();
    }

    /**
     * Finds the innermost methods that draw the whole part. Some mods draw a part in more than one step, for example the background before something else, so there can be one for each.
     */
    @NotNull
    private static List<String> findMethods(@NotNull HudPart part, @NotNull String modId) {
        Map<String, List<String>> commonByStart = new LinkedHashMap<>();
        for (TraceNode node : part.state.codePaths) {
            List<String> steps = getSteps(node, modId).stream().map(HudFileSuggestions::getName).toList();
            if (!steps.isEmpty()) commonByStart.merge(steps.getFirst(), steps, HudFileSuggestions::getCommonStart);
        }
        List<String> methods = new ArrayList<>();
        for (List<String> steps : commonByStart.values()) methods.add(steps.getLast());
        return methods;
    }

    @NotNull
    private static List<String> getCommonStart(@NotNull List<String> first, @NotNull List<String> second) {
        int same = 0;
        while ((same < first.size()) && (same < second.size()) && first.get(same).equals(second.get(same))) same++;
        return first.subList(0, same);
    }

    /**
     * Finds out what tells apart the things that the method draws.
     */
    @Nullable
    private static String findExpression(@NotNull Set<HudPart> parts, @NotNull String method, @NotNull String modId) {
        Set<Object> objects = Collections.newSetFromMap(new IdentityHashMap<>());
        for (HudPart part : parts) {
            for (TraceNode node : part.state.codePaths) {
                // If the method calls itself, the outermost call counts, like in the file
                TraceNode step = getSteps(node, modId).stream().filter(n -> getName(n).equals(method)).findFirst().orElse(null);
                if (step == null) continue;
                if (step.getInstance() == null) return null;
                if (step.getObject() != null) objects.add(step.getObject());
            }
        }
        if (objects.size() < 2) return null;
        for (String text : ID_EXPRESSIONS) {
            ObjectExpression expression = ObjectExpression.parse(text);
            if (objects.stream().map(expression::getName).filter(Objects::nonNull).distinct().count() == objects.size()) return text;
        }
        return null;
    }

}
