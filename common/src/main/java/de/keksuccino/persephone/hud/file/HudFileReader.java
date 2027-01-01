package de.keksuccino.persephone.hud.file;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import de.keksuccino.persephone.hud.weave.VanillaHudMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Turns the JSON of a HUD file into a {@link HudFile}. A mistake only removes the thing that it's in, and everything else still works.
 *
 * <p>The messages are for developers who never saw one of these files before. So they tell what's wrong, and how to do it right.</p>
 */
final class HudFileReader {

    private static final int NEWEST_FORMAT = 1;
    private static final String MINECRAFT = "minecraft";
    private static final String FORMAT = "format";
    private static final String PARTS = "parts";
    private static final String LISTENER = "listener";
    private static final String DRAWN_BY = "drawn_by";
    private static final String NAME = "name";
    private static final String ONE_PER = "one_per";
    private static final String PARENT = "parent";
    private static final String REPLACES = "replaces";
    private static final String RENAMED_FROM = "renamed_from";
    private static final List<String> FILE_KEYS = List.of("$schema", FORMAT, LISTENER, PARTS);
    private static final List<String> PART_KEYS = List.of(DRAWN_BY, NAME, ONE_PER, PARENT, REPLACES, RENAMED_FROM);
    private static final Pattern VALID_KEY = Pattern.compile("[a-z0-9_./*-]+");
    private static final Pattern LAYER_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private final String modId;
    private final String location;
    private final HudFileProblems problems;

    private HudFileReader(@NotNull String modId, @NotNull String location, @NotNull HudFileProblems problems) {
        this.modId = modId;
        this.location = location;
        this.problems = problems;
    }

    /**
     * @param location for messages
     * @param problems gets everything that is wrong in the file
     * @return NULL if nothing in the file works.
     */
    @Nullable
    static HudFile read(@NotNull String modId, @NotNull String location, @NotNull Reader content, @NotNull HudFileProblems problems) throws IOException {
        JsonObject root;
        try {
            JsonReader json = new JsonReader(content);
            // Allows comments
            json.setStrictness(Strictness.LENIENT);
            root = JsonParser.parseReader(json).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException ex) {
            problems.setUnusable("It isn't valid JSON: " + describe(ex));
            return null;
        }
        return new HudFileReader(modId, location, problems).read(root);
    }

    /** Gson puts the class of an exception before its message, and a link behind it. */
    @NotNull
    private static String describe(@NotNull Exception ex) {
        return String.valueOf(ex.getMessage()).replaceAll("(?s)\n.*", "").replaceAll("^[a-zA-Z.]+Exception: ", "");
    }

    @Nullable
    private HudFile read(@NotNull JsonObject root) {
        this.checkKeys("", root, FILE_KEYS);
        int format = isNumber(root.get(FORMAT)) ? root.get(FORMAT).getAsInt() : NEWEST_FORMAT;
        if (format > NEWEST_FORMAT) {
            this.problems.setUnusable("It has the format " + format + ", which needs a newer version of Persephone.");
            return null;
        }
        if (!(root.get(PARTS) instanceof JsonObject parts)) {
            this.problems.setUnusable("\"parts\" is missing.");
            return null;
        }
        List<HudFilePart> result = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : parts.entrySet()) {
            HudFilePart part = this.readPart(entry.getKey(), entry.getValue());
            if (part != null) result.add(part);
        }
        for (HudFilePart part : result) this.checkParent(part, parts);
        String listener = this.readText(root, LISTENER, LISTENER);
        MethodReference listenerMethod = (listener != null) ? MethodReference.parse(listener) : null;
        if ((listener != null) && (listenerMethod == null)) this.problems.add(LISTENER, "This has to be a method, like com.example.HudSupport#onHudChange.");
        return new HudFile(this.modId, this.location, List.copyOf(result), listenerMethod);
    }

    @Nullable
    private HudFilePart readPart(@NotNull String key, @NotNull JsonElement value) {
        String path = PARTS + "." + key;
        JsonObject part;
        if (value instanceof JsonObject object) {
            part = object;
        } else {
            // The short form, which only tells what draws the part
            part = new JsonObject();
            part.add(DRAWN_BY, value);
        }
        this.checkKeys(path + ".", part, PART_KEYS);
        if (!VALID_KEY.matcher(key).matches()) {
            this.problems.add(path, "The key can only have the characters a-z, 0-9, _, -, . and /, because it's the second half of the ID.");
            return null;
        }
        if (!part.has(DRAWN_BY)) {
            this.problems.add(path, "\"drawn_by\" is missing, so nothing can belong to this part.");
            return null;
        }
        List<MethodReference> methods = new ArrayList<>();
        List<String> layers = new ArrayList<>();
        for (String source : this.readTexts(part, DRAWN_BY, path)) this.readSource(source, path + "." + DRAWN_BY, methods, layers);

        boolean many = key.contains(HudFilePart.PLACEHOLDER);
        String onePer = this.readText(part, ONE_PER, path + "." + ONE_PER);
        ObjectExpression expression = (onePer != null) ? ObjectExpression.parse(onePer) : null;
        if ((onePer != null) && (expression == null)) {
            this.problems.add(path + "." + ONE_PER, "'" + onePer + "' has to start with this. or with a parameter like arg1, and can go on with fields and methods without parameters, like this.getId().");
            return null;
        }
        if (many && (onePer == null)) {
            this.problems.add(path, "A key with * also needs \"one_per\", which tells what to put there.");
            return null;
        }
        if (!many && (onePer != null)) {
            this.problems.add(path, "\"one_per\" makes many parts, so the key needs a * where the value goes, like '" + key + "/*'.");
            return null;
        }
        if (methods.isEmpty() && layers.isEmpty()) return null;

        String parent = this.readId(part, PARENT, path);
        String replaces = this.readId(part, REPLACES, path);
        if ((parent != null) && (replaces != null)) {
            this.problems.add(path, "A part can't have both \"parent\" and \"replaces\". It already is the part that it replaces.");
            parent = null;
        }
        String name = this.readText(part, NAME, path + "." + NAME);
        // Both get their value from the same object
        ObjectExpression nameSource = ((name != null) && (expression != null)) ? ObjectExpression.parse(name) : null;
        if ((nameSource != null) && (nameSource.argument() != expression.argument())) {
            this.problems.add(path + "." + NAME, "This has to start with the same thing as \"one_per\".");
            nameSource = null;
            name = null;
        }
        List<String> oldIds = this.readTexts(part, RENAMED_FROM, path).stream().map(this::completeId).toList();
        return new HudFilePart(this.modId, key, List.copyOf(methods), List.copyOf(layers), (nameSource == null) ? name : null, nameSource, expression, parent, replaces, oldIds);
    }

    private void readSource(@NotNull String source, @NotNull String path, @NotNull List<MethodReference> methods, @NotNull List<String> layers) {
        MethodReference method = MethodReference.parse(source);
        if ((method != null) && method.isLambda()) {
            this.problems.add(path, "'" + method.method() + "' is the name of a lambda, which can be different in every build. Move its code into a normal method, or use the ID of the HUD layer if it gets registered as one.");
        } else if (method != null) {
            methods.add(method);
        } else if (LAYER_ID.matcher(source).matches()) {
            layers.add(source);
        } else {
            this.problems.add(path, "'" + source + "' is no method, which looks like com.example.ClockHud#render, and no ID of a HUD layer, which looks like mymod:clock.");
        }
    }

    private void checkParent(@NotNull HudFilePart part, @NotNull JsonObject parts) {
        for (String id : new String[]{part.parent(), part.replaces()}) {
            if (id == null) continue;
            String path = PARTS + "." + part.key() + "." + (id.equals(part.parent()) ? PARENT : REPLACES);
            String namespace = id.substring(0, id.indexOf(':'));
            String name = id.substring(id.indexOf(':') + 1);
            if (namespace.equals(this.modId) && !parts.has(name)) this.problems.add(path, "There is no part '" + name + "' in this file." + Spelling.suggest(name, parts.keySet()));
            if (namespace.equals(MINECRAFT) && !isVanillaPart(name)) this.problems.add(path, "Minecraft has no part with the ID '" + id + "'." + suggestVanillaPart(name));
        }
    }

    /** Effects and boss bars have children that only exist while they are there, like {@code effects/speed}. */
    private static boolean isVanillaPart(@NotNull String name) {
        return VanillaHudMap.getParts().contains(name) || name.startsWith("effects/") || name.startsWith("boss_bars/");
    }

    /** Most people know the names of the layers of their mod loader, which are different. */
    @NotNull
    private static String suggestVanillaPart(@NotNull String name) {
        String partOfLayer = VanillaHudMap.getPartOfLayer(name);
        if (partOfLayer != null) return " That's the name of a HUD layer. The part is called 'minecraft:" + partOfLayer + "'.";
        String suggestion = Spelling.suggest(name, VanillaHudMap.getParts());
        return suggestion.isEmpty() ? " These exist: " + String.join(", ", VanillaHudMap.getParts()) + "." : suggestion;
    }

    // ---------------------------------------- Values ----------------------------------------

    private void checkKeys(@NotNull String path, @NotNull JsonObject object, @NotNull List<String> known) {
        for (String key : object.keySet()) if (!known.contains(key)) this.problems.add(path + key, "This key doesn't exist, so it gets ignored." + Spelling.suggest(key, known));
    }

    private static boolean isNumber(@Nullable JsonElement element) {
        return (element != null) && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber();
    }

    private static boolean isText(@Nullable JsonElement element) {
        return (element != null) && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }

    @Nullable
    private String readText(@NotNull JsonObject object, @NotNull String key, @NotNull String path) {
        if (!object.has(key)) return null;
        if (isText(object.get(key))) return object.get(key).getAsString();
        this.problems.add(path, "This has to be a text.");
        return null;
    }

    /**
     * Reads a text or a list of texts.
     */
    @NotNull
    private List<String> readTexts(@NotNull JsonObject object, @NotNull String key, @NotNull String path) {
        JsonElement value = object.get(key);
        if (value == null) return List.of();
        List<String> texts = new ArrayList<>();
        for (JsonElement element : value.isJsonArray() ? value.getAsJsonArray() : List.of(value)) {
            if (isText(element)) texts.add(element.getAsString());
            else this.problems.add(path + "." + key, "This has to be a text, or a list of texts.");
        }
        return texts;
    }

    @Nullable
    private String readId(@NotNull JsonObject object, @NotNull String key, @NotNull String path) {
        String id = this.readText(object, key, path + "." + key);
        return (id != null) ? this.completeId(id) : null;
    }

    /** IDs without a namespace are parts of the same file. */
    @NotNull
    private String completeId(@NotNull String id) {
        return id.contains(":") ? id : this.modId + ":" + id;
    }

}
