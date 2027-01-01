package de.keksuccino.persephone.hud.find;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Finds out which methods of a mod draw things that have nothing to do with each other, by looking at where they draw. These get their own parts, which belong to the part that has all of them.
 *
 * <p>Everything stays together until it's sure that it isn't one thing. And a single method never gets split, also if it draws at many places, because then nothing in the code would tell these places
 * apart.</p>
 */
final class AreaSplitter {

    /** Two methods with at most this many pixels between them draw the same thing, like an icon and the text next to it. Mods also leave some space between the columns of a list. */
    private static final float MAX_GAP = 16.0F;
    /** Every method gets compared with all others, so there has to be a limit. Mods with more methods than that build one thing out of many small objects. */
    private static final int MAX_METHODS = 32;

    private final ModParts mod;
    private final PartRecord host;
    private final List<Method> methods = new ArrayList<>();

    /**
     * @param host the part that has all methods
     */
    AreaSplitter(@NotNull ModParts mod, @NotNull PartRecord host) {
        this.mod = mod;
        this.host = host;
    }

    /**
     * @param steps the methods on the way to the one that draws, which is the last of them
     * @return NULL if there are already too many methods.
     */
    @Nullable
    Method getMethod(@NotNull List<String> steps) {
        for (Method method : this.methods) if (method.steps.equals(steps)) return method;
        if (this.methods.size() == MAX_METHODS) return null;
        Method method = new Method(steps, this.methods.size());
        method.part = this.mod.find(PartRecord.Kind.METHODS, method.path, this.host);
        this.methods.add(method);
        return method;
    }

    /**
     * Returns the key of a method for {@link PartRecord.Kind#METHODS}.
     */
    @NotNull
    static String createPath(@NotNull List<String> steps) {
        return String.join(">", steps);
    }

    /**
     * @return True if a method belongs to another part now.
     */
    boolean endFrame() {
        boolean learned = false;
        for (Method method : this.methods) if (!method.area.isEmpty()) learned |= this.compareWithOlderMethods(method);
        for (Method method : this.methods) method.area.clear();
        return learned && this.updateParts();
    }

    /**
     * @return True if two methods have another {@link Relation} now.
     */
    private boolean compareWithOlderMethods(@NotNull Method method) {
        boolean learned = false;
        for (int i = 0; i < method.relations.length; i++) {
            Method older = this.methods.get(i);
            if (older.area.isEmpty() || (method.relations[i] == Relation.APART)) continue;
            Relation relation = method.area.isNear(older.area, MAX_GAP) ? Relation.TOGETHER : Relation.APART;
            learned |= method.relations[i] != relation;
            method.relations[i] = relation;
        }
        return learned;
    }

    private boolean updateParts() {
        boolean changed = false;
        Set<PartRecord> used = new HashSet<>();
        for (List<Method> group : this.findGroups()) {
            List<PartRecord> parts = group.stream().map(method -> method.part).filter(Objects::nonNull).distinct().toList();
            // There is something new around more than one part, like a background. So it doesn't belong to one of them.
            if (parts.size() > 1) continue;
            PartRecord part = parts.isEmpty() ? null : parts.getFirst();
            if ((part == null) || !used.add(part)) {
                part = this.isAlone(group) ? this.createPart(group) : null;
                if (part == null) continue;
            }
            for (Method method : group) {
                if (method.part == part) continue;
                if (method.part != null) method.part.keys.remove(method.path);
                method.part = part;
                part.keys.add(method.path);
                changed = true;
            }
        }
        return changed;
    }

    private boolean isAlone(@NotNull List<Method> group) {
        for (Method method : group) for (Method other : this.methods) if (!group.contains(other) && (getRelation(method, other) == Relation.APART)) return true;
        return false;
    }

    @Nullable
    private PartRecord createPart(@NotNull List<Method> group) {
        Set<String> paths = new TreeSet<>();
        List<String> ownSteps = new ArrayList<>();
        for (Method method : group) {
            paths.add(method.path);
            // What all methods have in common says nothing about this part
            for (String step : method.steps) if (!this.methods.stream().allMatch(other -> other.steps.contains(step))) ownSteps.add(step);
        }
        if (ownSteps.isEmpty()) ownSteps.add(group.getFirst().steps.getLast());
        return this.mod.create(PartRecord.Kind.METHODS, paths, this.host, PartNamer.getMethodNames(this.mod.modId, ownSteps));
    }

    /**
     * Returns all methods that draw the same thing, also if they only belong together because of something between them.
     */
    @NotNull
    private List<List<Method>> findGroups() {
        List<List<Method>> groups = new ArrayList<>();
        List<Method> open = new ArrayList<>(this.methods);
        while (!open.isEmpty()) {
            List<Method> group = new ArrayList<>(List.of(open.removeFirst()));
            for (int i = 0; i < group.size(); i++) {
                Method method = group.get(i);
                for (Method other : List.copyOf(open)) {
                    if (!belongTogether(method, other)) continue;
                    open.remove(other);
                    group.add(other);
                }
            }
            groups.add(group);
        }
        return groups;
    }

    private static boolean belongTogether(@NotNull Method first, @NotNull Method second) {
        Relation relation = getRelation(first, second);
        if ((first.part == null) || (second.part == null)) return relation == Relation.TOGETHER;
        // Things that were two parts once stay two parts, also if somebody moves them on top of each other
        return (first.part == second.part) && (relation != Relation.APART);
    }

    @Nullable
    private static Relation getRelation(@NotNull Method first, @NotNull Method second) {
        int firstIndex = first.relations.length;
        int secondIndex = second.relations.length;
        return (firstIndex > secondIndex) ? first.relations[secondIndex] : second.relations[firstIndex];
    }

    private enum Relation {

        /** They were always close to each other when both were there. */
        TOGETHER,
        /** They were at different places at least once. That never changes again. */
        APART

    }

    /**
     * A method that draws something, and everything that is known about it.
     */
    static final class Method {

        /** Where it draws in the current frame. */
        final Area area = new Area();
        /** NULL as long as it only belongs to the part that has all methods. */
        @Nullable
        PartRecord part;
        private final List<String> steps;
        private final String path;
        /** One for every method that was there before this one. NULL as long as both were never there at the same time. */
        private final Relation[] relations;

        private Method(@NotNull List<String> steps, int index) {
            this.steps = steps;
            this.path = createPath(steps);
            this.relations = new Relation[index];
        }

    }

}
