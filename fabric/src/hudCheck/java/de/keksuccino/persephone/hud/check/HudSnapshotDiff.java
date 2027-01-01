package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Finds out what really changed between two snapshots of the HUD.<br>
 * A simple text comparison shows a renamed method as two big blocks, and a renamed pipeline in every single draw call.
 * This recognizes renamed, moved and split methods first, and only reports what is left after that.
 */
final class HudSnapshotDiff {

    /** A step that is only in one of the snapshots, with its method. */
    private record Loose(@NotNull HudMethod method, @NotNull HudStep step) {}

    private final HudSnapshot before;
    private final HudSnapshot after;
    private final MethodMatcher methods;
    private final Renames renames;
    private final List<SnapshotChange> changes = new ArrayList<>();

    HudSnapshotDiff(@NotNull HudSnapshot before, @NotNull HudSnapshot after) {
        this.before = before;
        this.after = after;
        this.methods = new MethodMatcher(before, after);
        this.renames = this.methods.renames();
        List<String> drawNames = this.renames.findDrawNames(before, after, this.methods.pairs());
        if (!drawNames.isEmpty()) this.changes.add(new SnapshotChange(SnapshotChange.Kind.DETAILS, List.of(), List.of(), "Draw methods or pipelines have other names now", drawNames));
        List<String> parameterTypes = this.renames.findParameterTypes(before, after, this.methods.pairs());
        if (!parameterTypes.isEmpty()) this.changes.add(new SnapshotChange(SnapshotChange.Kind.PARAMETERS, List.of(), List.of(), "Classes have other names now, everywhere in the HUD", parameterTypes));
        this.reportEntries();
        this.reportRenames();
        this.reportSteps();
        this.reportTextures();
        this.reportCollector();
        this.changes.sort(Comparator.comparing(SnapshotChange::kind));
    }

    /** Gets everything that changed, the most important things first. Empty if both snapshots are the same. */
    @NotNull
    List<SnapshotChange> changes() {
        return this.changes;
    }

    /** Gets the new name of a method, as class and name without parameters. It is the same one if the method is gone or kept its name. */
    @NotNull
    String newName(@NotNull String shortName) {
        return this.renames.newName(shortName);
    }

    private void reportEntries() {
        Set<String> oldEntries = this.before.entries().stream().map(entry -> this.newName(HudMethod.shortName(entry))).collect(Collectors.toSet());
        for (String entry : this.after.entries()) {
            String name = HudMethod.shortName(entry);
            if (!oldEntries.contains(name)) this.changes.add(new SnapshotChange(SnapshotChange.Kind.ADDED, List.of(), List.of(name), name + " is a new place that starts to draw a picture, next to the ones from before", List.of()));
        }
    }

    private void reportRenames() {
        // A renamed class renames all of its methods. That is one change, not many.
        Map<String, List<MethodMatcher.Pair>> renamesByClass = new TreeMap<>();
        Map<String, List<String>> parameterChanges = new TreeMap<>();
        for (MethodMatcher.Pair pair : this.methods.pairs()) {
            if (!pair.before().shortName().equals(pair.after().shortName())) {
                renamesByClass.computeIfAbsent(pair.before().className() + " to " + pair.after().className(), key -> new ArrayList<>()).add(pair);
            }
            if (!this.renames.parameters(pair.before()).equals(Renames.parametersOf(pair.after().name()))) {
                parameterChanges.computeIfAbsent(this.describeParameters(pair), key -> new ArrayList<>()).add(pair.after().shortName());
            }
        }
        renamesByClass.forEach((classes, renamed) -> {
            List<String> oldNames = renamed.stream().map(pair -> pair.before().shortName()).distinct().toList();
            List<String> newNames = renamed.stream().map(pair -> pair.after().shortName()).distinct().toList();
            boolean sameClass = renamed.getFirst().before().className().equals(renamed.getFirst().after().className());
            List<String> lines = renamed.stream().map(pair -> {
                String oldName = HudMethod.methodPart(pair.before().shortName());
                String newName = HudMethod.methodPart(pair.after().shortName());
                return oldName.equals(newName) ? oldName : oldName + " -> " + newName;
            }).distinct().toList();
            String text = sameClass ? "Renamed in " + renamed.getFirst().after().className() : "Code moved from " + classes;
            this.changes.add(new SnapshotChange(SnapshotChange.Kind.MOVED, oldNames, newNames, text, lines));
        });
        parameterChanges.forEach((change, methods) -> {
            List<String> names = methods.stream().distinct().toList();
            this.changes.add(new SnapshotChange(SnapshotChange.Kind.PARAMETERS, names, names, change, names));
        });
    }

    private String describeParameters(@NotNull MethodMatcher.Pair pair) {
        List<String> oldParameters = this.renames.parameters(pair.before());
        List<String> newParameters = Renames.parametersOf(pair.after().name());
        List<String> removed = new ArrayList<>(oldParameters);
        List<String> added = new ArrayList<>(newParameters);
        newParameters.forEach(removed::remove);
        oldParameters.forEach(added::remove);
        if (removed.isEmpty() && added.isEmpty()) return "Parameters in another order";
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) parts.add("New parameters: " + String.join(", ", added));
        if (!removed.isEmpty()) parts.add("Parameters are gone: " + String.join(", ", removed));
        return String.join(". ", parts);
    }

    private void reportSteps() {
        List<Loose> removed = new ArrayList<>();
        List<Loose> added = new ArrayList<>();
        for (MethodMatcher.Pair pair : this.methods.pairs()) this.compareSteps(pair, removed, added);
        for (HudMethod method : this.methods.gone()) method.structure().forEach(step -> removed.add(new Loose(method, this.renames.apply(step))));
        for (HudMethod method : this.methods.added()) method.structure().forEach(step -> added.add(new Loose(method, step)));

        // The same draw call missing in one method and new in another one just moved there, for example because a method got split.
        Map<String, List<Loose[]>> moves = new LinkedHashMap<>();
        for (boolean sameClass : new boolean[] {true, false}) {
            for (Loose loose : new ArrayList<>(added)) {
                Loose origin = removed.stream().filter(other -> sameStep(other.step, loose.step)).filter(other -> sameClass ? other.method.className().equals(loose.method.className()) : isTelling(loose.step)).findFirst().orElse(null);
                if (origin == null) continue;
                removed.remove(origin);
                added.remove(loose);
                moves.computeIfAbsent(origin.method.shortName() + " to " + loose.method.shortName(), key -> new ArrayList<>()).add(new Loose[] {origin, loose});
            }
        }
        moves.forEach((place, steps) -> {
            List<String> lines = steps.stream().map(step -> step[1].step.structure().strip()).filter(line -> !line.startsWith(HudStep.Kind.STRATUM.id)).toList();
            if (!lines.isEmpty()) this.changes.add(new SnapshotChange(SnapshotChange.Kind.MOVED, List.of(steps.getFirst()[0].method.shortName()), List.of(steps.getFirst()[1].method.shortName()), "Moved from " + place, lines));
        });
        this.reportLoose(added, true);
        this.reportLoose(removed, false);
    }

    /** A plain rectangle or text looks like every other one, so finding one in another class doesn't mean that it moved there. */
    private static boolean isTelling(@NotNull HudStep step) {
        return !step.textures().isEmpty() && !step.text().contains("<parameter>") || step.kind() == HudStep.Kind.CALL;
    }

    private static boolean sameStep(@NotNull HudStep first, @NotNull HudStep second) {
        return first.kind() == second.kind() && first.text().equals(second.text());
    }

    private void compareSteps(@NotNull MethodMatcher.Pair pair, @NotNull List<Loose> removed, @NotNull List<Loose> added) {
        List<HudStep> oldSteps = pair.before().structure().stream().map(this.renames::apply).toList();
        List<HudStep> newSteps = pair.after().structure().stream().map(Renames::withoutRedundantTarget).toList();
        List<int[]> matches = match(oldSteps.stream().map(HudStep::structure).toList(), newSteps.stream().map(HudStep::structure).toList());
        List<HudStep> oldLeft = new ArrayList<>(oldSteps);
        List<HudStep> newLeft = new ArrayList<>(newSteps);
        for (int[] match : matches.reversed()) {
            oldLeft.remove(match[0]);
            newLeft.remove(match[1]);
        }
        List<String> reordered = new ArrayList<>();
        for (HudStep step : new ArrayList<>(newLeft)) {
            HudStep origin = oldLeft.stream().filter(other -> sameStep(other, step)).findFirst().orElse(null);
            if (origin == null) continue;
            oldLeft.remove(origin);
            newLeft.remove(step);
            if (step.kind() != HudStep.Kind.STRATUM) reordered.add(step.structure().strip());
        }
        List<String> names = List.of(pair.after().shortName());
        if (!reordered.isEmpty()) this.changes.add(new SnapshotChange(SnapshotChange.Kind.REORDERED, List.of(pair.before().shortName()), names, "Comes earlier or later in " + names.getFirst(), reordered));
        oldLeft.forEach(step -> removed.add(new Loose(pair.before(), step)));
        newLeft.forEach(step -> added.add(new Loose(pair.after(), step)));
        this.compareDetails(pair, oldSteps, newSteps, matches);
    }

    private void compareDetails(@NotNull MethodMatcher.Pair pair, @NotNull List<HudStep> oldSteps, @NotNull List<HudStep> newSteps, @NotNull List<int[]> matches) {
        List<String> lines = new ArrayList<>();
        for (int[] match : matches) {
            HudStep oldStep = oldSteps.get(match[0]);
            HudStep newStep = newSteps.get(match[1]);
            if (oldStep.details().equals(newStep.details()) || newStep.text().endsWith(HudStep.NOT_HUD)) continue;
            lines.add(newStep.structure().strip());
            lines.add("    was " + orNothing(oldStep.details()));
            lines.add("    now " + orNothing(newStep.details()));
        }
        String oldTransforms = this.renames.renameClasses(transforms(pair.before()));
        String newTransforms = transforms(pair.after());
        if (!oldTransforms.equals(newTransforms)) lines.addAll(List.of("pose", "    was " + orNothing(oldTransforms), "    now " + orNothing(newTransforms)));
        if (!lines.isEmpty()) this.changes.add(new SnapshotChange(SnapshotChange.Kind.DETAILS, List.of(pair.before().shortName()), List.of(pair.after().shortName()), pair.after().shortName(), lines));
    }

    private static String orNothing(@NotNull String details) {
        return details.isEmpty() ? "nothing" : details;
    }

    private static String transforms(@NotNull HudMethod method) {
        return method.steps().stream().filter(HudStep::isDetail).map(step -> step.text() + "(" + step.details() + ")").collect(Collectors.joining(" "));
    }

    /** Reports steps that have no counterpart, grouped by their method. */
    private void reportLoose(@NotNull List<Loose> steps, boolean added) {
        Map<HudMethod, List<HudStep>> byMethod = new LinkedHashMap<>();
        for (Loose loose : steps) byMethod.computeIfAbsent(loose.method, key -> new ArrayList<>()).add(loose.step);
        byMethod.forEach((method, list) -> {
            boolean whole = added ? this.methods.added().contains(method) : this.methods.gone().contains(method);
            boolean draws = list.stream().anyMatch(step -> step.kind() == HudStep.Kind.DRAW);
            List<String> name = List.of(method.shortName());
            List<String> lines = list.stream().map(step -> (added ? "+ " : "- ") + step.structure().strip()).toList();
            SnapshotChange.Kind kind = !draws ? SnapshotChange.Kind.REORDERED : added ? SnapshotChange.Kind.ADDED : SnapshotChange.Kind.REMOVED;
            String text = method.shortName() + (whole ? (added ? " is new" : " is gone") : (added ? " has something new" : " lost something"));
            this.changes.add(new SnapshotChange(kind, added ? List.of() : name, added ? name : List.of(), text, lines));
        });
    }

    private void reportTextures() {
        this.reportTextures(this.after, this.before, SnapshotChange.Kind.ADDED, "New textures");
        this.reportTextures(this.before, this.after, SnapshotChange.Kind.REMOVED, "Textures are gone");
    }

    /** Only for textures that no draw call names directly. The others are already part of a reported draw call. */
    private void reportTextures(@NotNull HudSnapshot snapshot, @NotNull HudSnapshot other, @NotNull SnapshotChange.Kind kind, @NotNull String title) {
        Set<String> known = allTextures(other);
        List<String> reported = new ArrayList<>();
        snapshot.textureGroups().forEach((group, textures) -> {
            List<String> missing = textures.stream().filter(texture -> !known.contains(texture) && !reported.contains(texture)).toList();
            reported.addAll(missing);
            List<String> users = snapshot.methods().values().stream().filter(method -> method.steps().stream().anyMatch(step -> step.textures().contains("<" + group + ">"))).map(HudMethod::shortName).distinct().toList();
            boolean added = kind == SnapshotChange.Kind.ADDED;
            if (!missing.isEmpty()) this.changes.add(new SnapshotChange(kind, added ? List.of() : users, added ? users : List.of(), title + " in " + group, missing));
        });
        List<String> missing = snapshot.otherSprites().stream().filter(sprite -> !known.contains(sprite)).toList();
        if (!missing.isEmpty()) this.changes.add(new SnapshotChange(kind, List.of(), List.of(), title + " in the HUD sprites of the game, and its code doesn't name them", missing));
    }

    /** Everything that records or changes the HUD hooks into this class, so a new way into it is always important. */
    private void reportCollector() {
        List<String> added = this.after.collector().stream().filter(method -> !this.before.collector().contains(method)).map(method -> "+ " + method).toList();
        List<String> removed = this.before.collector().stream().filter(method -> !this.after.collector().contains(method)).map(method -> "- " + method).toList();
        List<String> lines = new ArrayList<>(added);
        lines.addAll(removed);
        if (!lines.isEmpty()) this.changes.add(new SnapshotChange(added.isEmpty() ? SnapshotChange.Kind.REMOVED : SnapshotChange.Kind.ADDED, List.of(), List.of(), "The class that collects everything drawn has other methods, check all hooks in there", lines));
    }

    private static Set<String> allTextures(@NotNull HudSnapshot snapshot) {
        Set<String> textures = new TreeSet<>(snapshot.otherSprites());
        snapshot.textureGroups().values().forEach(textures::addAll);
        snapshot.methods().values().forEach(method -> method.steps().forEach(step -> textures.addAll(snapshot.texturesOf(step))));
        return textures;
    }

    /** Finds the longest list of lines that both sides have in the same order, as pairs of positions. */
    @NotNull
    static List<int[]> match(@NotNull List<String> first, @NotNull List<String> second) {
        int[][] lengths = new int[first.size() + 1][second.size() + 1];
        for (int i = first.size() - 1; i >= 0; i--) {
            for (int j = second.size() - 1; j >= 0; j--) {
                lengths[i][j] = first.get(i).equals(second.get(j)) ? lengths[i + 1][j + 1] + 1 : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
            }
        }
        List<int[]> matches = new ArrayList<>();
        for (int i = 0, j = 0; i < first.size() && j < second.size();) {
            if (first.get(i).equals(second.get(j))) matches.add(new int[] {i++, j++});
            else if (lengths[i + 1][j] >= lengths[i][j + 1]) i++;
            else j++;
        }
        return matches;
    }

}
