package de.keksuccino.persephone.hud.find;

import de.keksuccino.persephone.hud.trace.TraceNode;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Finds the parts of mods that don't know anything about Persephone, only with the help of the code path that draws them.
 *
 * <ul>
 *     <li>Everything that a mod draws at one place in the code is one part. That place is a HUD layer, a part of Minecraft that the mod adds something to, or an event.</li>
 *     <li>If the mod has an object for every module, every module is a part that belongs to this one. An object is only a module if it has an ID, or if there are more classes with the same method.</li>
 *     <li>Without modules, methods that draw at different places are parts that belong to it, see {@link AreaSplitter}.</li>
 * </ul>
 *
 * <p>A code path always belongs to exactly one part, and that never depends on what is visible right now. So the result can get kept until {@link #endFrame()} says that something new got found out. All of
 * this can also get saved, so most of it only happens once.</p>
 *
 * <p>If it isn't clear if something is one part or more, it stays one. And if it isn't clear if something is an old part or a new one, it's a new one, because changes of a player must never end up at something
 * else.</p>
 *
 * <p>Everything in here has to get called in the render thread.</p>
 */
@ApiStatus.Internal
public final class PartFinder {

    /** The name of everything that has no telling name in the code, and of the part that has all others of a mod. */
    public static final String NAMELESS = "hud";

    private final Function<? super TraceNode, String> hostId;
    private final BiPredicate<? super String, ? super String> dependsOn;
    private final PartMemory memory;
    private final Map<PartRecord, AreaSplitter> splitters = new LinkedHashMap<>();
    /** For every method, the classes of all objects it got called for. */
    private final Map<String, Set<String>> classesOfMethods = new HashMap<>();
    private boolean changed;

    /**
     * @param file where everything gets saved that has to be the same after a restart
     * @param hostId returns what the code inside of a node belongs to, or NULL if the node says nothing about that. If Minecraft draws one of its parts there, it's the ID of that part, like
     *               {@code minecraft:food}. If it's a HUD layer of a mod, it's the ID of the layer. <b>Everything that starts with {@code minecraft:} has to be a real part</b>, so if a mod uses this for its own
     *               layer, leave it away
     * @param dependsOn tells if the first mod needs the second one. Libraries never own what they draw for other mods
     * @param versionOf returns something that changes with every update of a mod
     */
    public PartFinder(@NotNull Path file, @NotNull Function<? super TraceNode, String> hostId, @NotNull BiPredicate<? super String, ? super String> dependsOn, @NotNull Function<? super String, String> versionOf) {
        this.hostId = hostId;
        this.dependsOn = dependsOn;
        this.memory = new PartMemory(file, versionOf);
    }

    /**
     * Call this before the first {@link #find}.
     *
     * @throws IOException if the file is broken. Everything still works then, but starts from the beginning, and the next {@link #save()} replaces the file.
     */
    public void load() throws IOException {
        this.memory.load();
    }

    /**
     * Writes the file if there is something new.
     */
    public void save() throws IOException {
        this.memory.save();
    }

    /**
     * Returns everything that is already known from earlier sessions, where parts always come after the ones they belong to.
     *
     * <p>After an update of a mod, its parts are only in there again after they showed up, because nobody knows if they still exist.</p>
     *
     * @param isInstalled tells if a mod is there right now
     */
    @NotNull
    public List<FoundPart> getKnownParts(@NotNull Predicate<? super String> isInstalled) {
        return this.memory.getKnownParts(isInstalled);
    }

    /**
     * False if there is no part with this ID anymore. That happens if something looked like a part at first, but isn't one.
     */
    public boolean isKnown(@NotNull String partId) {
        return this.memory.contains(partId);
    }

    /**
     * Finds the part that a code path draws. This is slow, so keep the result until {@link #endFrame()} returns true.
     *
     * <p>Only use this for things in the HUD. For code that draws something in a screen, this would find parts too.</p>
     *
     * @return NULL if no mod draws there.
     */
    @Nullable
    public FoundPart find(@NotNull TraceNode node) {
        CodePath path = CodePath.of(node, this.hostId, this.dependsOn);
        if (path == null) return null;
        ModParts mod = this.memory.get(path.modId());
        PartRecord host = mod.findOrCreate(PartRecord.Kind.HOST, path.host(), null, () -> PartNamer.getHostNames(path));
        if (host == null) return null;
        PartRecord module = this.findModule(mod, path, host);
        if (module != host) return new FoundPart(path.modId(), module, null);
        AreaSplitter.Method method = path.isObfuscated() ? null : this.splitters.computeIfAbsent(host, key -> new AreaSplitter(mod, host)).getMethod(path.getCode());
        if (method == null) return new FoundPart(path.modId(), host, null);
        return new FoundPart(path.modId(), (method.part != null) ? method.part : host, method.area);
    }

    /**
     * Returns the ID that {@link #find} returned for a code path in an earlier session, without finding anything new. If the part has an official ID now, everything that players saved for the old one still has
     * to work.
     *
     * @return NULL if nobody had to find it until now.
     */
    @Nullable
    public String findSavedId(@NotNull TraceNode node) {
        CodePath path = CodePath.of(node, this.hostId, this.dependsOn);
        ModParts mod = (path != null) ? this.memory.getIfKnown(path.modId()) : null;
        PartRecord host = (mod != null) ? mod.search(PartRecord.Kind.HOST, path.host(), null) : null;
        if (host == null) return null;
        PartRecord part = host;
        for (CodePath.Step step : path.steps()) {
            PartRecord module = null;
            if (step.name() != null) module = mod.search(PartRecord.Kind.OBJECT, step.name(), part);
            else if (step.type() != null) module = mod.search(PartRecord.Kind.CLASS, step.type(), part);
            if (module != null) part = module;
        }
        if (part != host) return part.id;
        PartRecord method = mod.search(PartRecord.Kind.METHODS, AreaSplitter.createPath(path.getCode()), host);
        if (method != null) return method.id;
        // A group still is a group, also if one of the things in it has an official ID now
        return mod.hasChildren(host) ? null : host.id;
    }

    /**
     * Returns the innermost module, or the host if there is none.
     */
    @NotNull
    private PartRecord findModule(@NotNull ModParts mod, @NotNull CodePath path, @NotNull PartRecord host) {
        PartRecord part = host;
        for (CodePath.Step step : path.steps()) {
            String key = (step.name() != null) ? step.name() : this.getModuleClass(mod, step, host);
            // Some mods have a HUD layer for every module, and both have the same ID
            if ((key == null) || CodePath.removeNamespace(key).equals(CodePath.removeNamespace(path.host()))) continue;
            PartRecord module = mod.findOrCreate((step.name() != null) ? PartRecord.Kind.OBJECT : PartRecord.Kind.CLASS, key, part, () -> PartNamer.getObjectNames(path.modId(), key));
            if (module != null) part = module;
        }
        return part;
    }

    /**
     * Returns the class of the object if that's enough to recognize a module, or NULL if the object is something else.
     */
    @Nullable
    private String getModuleClass(@NotNull ModParts mod, @NotNull CodePath.Step step, @NotNull PartRecord host) {
        String type = step.type();
        if (type == null) return null;
        if (step.numbered()) this.changed |= mod.addAmbiguousClass(type);
        if (mod.isAmbiguousClass(type)) return null;
        // Nearly every method belongs to an object, so this alone says nothing. But if there are more classes that do the same thing in their own way, these are the modules of the mod.
        // Classes at different places don't count, because they already are separate parts, for example if every module has its own HUD layer.
        Set<String> classes = this.classesOfMethods.computeIfAbsent(host.id + "|" + step.code(), key -> new HashSet<>());
        // The first one didn't look like a module until now
        if (classes.add(type) && (classes.size() == 2)) this.changed |= classes.stream().anyMatch(other -> !isKnownModule(mod, other));
        return ((classes.size() > 1) || isKnownModule(mod, type)) ? type : null;
    }

    private static boolean isKnownModule(@NotNull ModParts mod, @NotNull String type) {
        return mod.find(PartRecord.Kind.CLASS, type, null) != null;
    }

    /**
     * Has to get called after everything got drawn.
     *
     * @return True if some code paths belong to other parts now, so every result of {@link #find} is out of date. This only happens while a mod draws something for the first time.
     */
    public boolean endFrame() {
        if (this.changed) {
            // There are new modules, so some of the methods belong to them now, and never should have been compared with the others
            this.changed = false;
            this.splitters.clear();
            return true;
        }
        boolean result = false;
        for (AreaSplitter splitter : this.splitters.values()) result |= splitter.endFrame();
        return result;
    }

}
