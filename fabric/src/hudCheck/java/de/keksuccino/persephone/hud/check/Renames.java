package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Everything that only has another name in a new version of the game. It can translate steps of the old version, so only real changes are left. */
final class Renames {

    static final Pattern PIPELINE = Pattern.compile("\\b\\w*Pipelines?\\.[A-Z0-9_]+\\b");
    static final Pattern CLASS = Pattern.compile("\\b[A-Z]\\w*[a-z]\\w*(\\.[A-Z]\\w*[a-z]\\w*)*");

    /** The new names of all methods, by their old ones. */
    private final Map<String, String> methodNames = new HashMap<>();
    /** The new names of classes, by their old ones. */
    private final Map<String, String> classNames = new HashMap<>();
    /** The new names of pipelines and draw methods, by their old ones. */
    private final Map<String, String> drawNames = new TreeMap<>();

    void addMethod(@NotNull HudMethod before, @NotNull HudMethod after) {
        this.methodNames.put(before.shortName(), after.shortName());
        // Nested classes and constants move together with their class.
        boolean sameName = HudMethod.methodPart(before.shortName()).equals(HudMethod.methodPart(after.shortName()));
        if (sameName && !before.className().equals(after.className())) this.classNames.putIfAbsent(before.className(), after.className());
    }

    /** Gets the new name of a method, as class and name without parameters. It is the same one if the method is gone or kept its name. */
    @NotNull
    String newName(@NotNull String shortName) {
        return this.methodNames.getOrDefault(shortName, shortName);
    }

    @NotNull
    String renameClasses(@NotNull String text) {
        if (this.classNames.isEmpty()) return text;
        return CLASS.matcher(text).replaceAll(match -> {
            String name = match.group();
            for (int end = name.length(); end > 0; end = name.lastIndexOf('.', end - 1)) {
                String renamed = this.classNames.get(name.substring(0, end));
                if (renamed != null) return Matcher.quoteReplacement(renamed + name.substring(end));
            }
            return Matcher.quoteReplacement(name);
        });
    }

    /** Finds pipelines and draw methods that have another name now. They are in nearly every method, so they would hide everything else. Returns what it found. */
    @NotNull
    List<String> findDrawNames(@NotNull HudSnapshot before, @NotNull HudSnapshot after, @NotNull List<MethodMatcher.Pair> pairs) {
        Map<String, Map<String, Integer>> votes = new TreeMap<>();
        for (MethodMatcher.Pair pair : pairs) {
            List<HudStep> oldSteps = pair.before().structure().stream().filter(step -> step.kind() == HudStep.Kind.DRAW).toList();
            List<HudStep> newSteps = pair.after().structure().stream().filter(step -> step.kind() == HudStep.Kind.DRAW).toList();
            if (oldSteps.size() != newSteps.size()) continue;
            for (int i = 0; i < oldSteps.size(); i++) {
                List<String> oldNames = drawNames(oldSteps.get(i));
                List<String> newNames = drawNames(newSteps.get(i));
                if (oldNames.size() != newNames.size()) continue;
                for (int j = 0; j < oldNames.size(); j++) votes.computeIfAbsent(oldNames.get(j), key -> new TreeMap<>()).merge(newNames.get(j), 1, Integer::sum);
            }
        }
        Set<String> oldNames = drawNames(before);
        Set<String> newNames = drawNames(after);
        votes.forEach((name, candidates) -> {
            String best = Collections.max(candidates.entrySet(), Map.Entry.comparingByValue()).getKey();
            if (!newNames.contains(name) && !oldNames.contains(best)) this.drawNames.put(name, best);
        });
        return this.drawNames.entrySet().stream().map(entry -> entry.getKey() + " -> " + entry.getValue()).toList();
    }

    /** Gets the draw method and the pipeline of a draw call. */
    private static List<String> drawNames(@NotNull HudStep step) {
        String[] words = step.text().split(" ");
        return words.length > 1 && PIPELINE.matcher(words[1]).matches() ? List.of(words[0], words[1]) : List.of(words[0]);
    }

    private static Set<String> drawNames(@NotNull HudSnapshot snapshot) {
        Set<String> names = new TreeSet<>();
        for (HudMethod method : snapshot.methods().values()) method.steps().stream().filter(step -> step.kind() == HudStep.Kind.DRAW).forEach(step -> names.addAll(drawNames(step)));
        return names;
    }

    /** Finds classes that have another name now and are only used as parameters, like the graphics class itself. Returns what it found. */
    @NotNull
    List<String> findParameterTypes(@NotNull HudSnapshot before, @NotNull HudSnapshot after, @NotNull List<MethodMatcher.Pair> pairs) {
        Map<String, Map<String, Integer>> votes = new TreeMap<>();
        for (MethodMatcher.Pair pair : pairs) {
            List<String> oldParameters = this.parameters(pair.before());
            List<String> newParameters = parametersOf(pair.after().name());
            if (oldParameters.size() != newParameters.size()) continue;
            for (int i = 0; i < oldParameters.size(); i++) votes.computeIfAbsent(oldParameters.get(i), key -> new TreeMap<>()).merge(newParameters.get(i), 1, Integer::sum);
        }
        Set<String> oldTypes = before.methods().keySet().stream().flatMap(name -> parametersOf(name).stream()).collect(Collectors.toSet());
        Set<String> newTypes = after.methods().keySet().stream().flatMap(name -> parametersOf(name).stream()).collect(Collectors.toSet());
        List<String> renamed = new ArrayList<>();
        votes.forEach((name, candidates) -> {
            Map.Entry<String, Integer> best = Collections.max(candidates.entrySet(), Map.Entry.comparingByValue());
            // A single method with a completely different type is just a new parameter.
            if (best.getValue() < 3 && !lastWord(name).equals(lastWord(best.getKey())) || newTypes.contains(name) || oldTypes.contains(best.getKey())) return;
            this.classNames.put(name, best.getKey());
            renamed.add(name + " -> " + best.getKey());
        });
        return renamed;
    }

    /** Gets the last word of a class name, like {@code Layer} for {@code GuiLayer}. */
    private static String lastWord(@NotNull String className) {
        return className.replaceFirst(".*(?=[A-Z][a-z]+$)", "");
    }

    /** Gets the parameters of a method from the old version, with the new names of their classes. */
    @NotNull
    List<String> parameters(@NotNull HudMethod oldMethod) {
        return parametersOf(oldMethod.name()).stream().map(this::renameClasses).toList();
    }

    @NotNull
    static List<String> parametersOf(@NotNull String name) {
        String parameters = name.substring(name.indexOf('(') + 1, name.length() - 1);
        return parameters.isEmpty() ? List.of() : Arrays.asList(parameters.split(", "));
    }

    /** Applies all known renames to a step from before, so only real changes are left. */
    @NotNull
    HudStep apply(@NotNull HudStep step) {
        // Whole names first, because some methods moved to another class than the rest of their old class.
        Map<String, String> names = step.kind() == HudStep.Kind.DRAW ? this.drawNames : this.methodNames;
        String text = Arrays.stream(step.text().split("(?<= )|(?= )|(?=,)")).map(word -> names.containsKey(word) ? names.get(word) : this.renameClasses(word)).collect(Collectors.joining());
        if (step.kind() == HudStep.Kind.CALL) text = sortTargets(this.renameInherited(step, text));
        return new HudStep(step.depth(), step.kind(), text, this.renameClasses(step.details()));
    }

    /** A call can name a class that only inherits the method. Then only the real method behind it is known to have a new name. */
    private String renameInherited(@NotNull HudStep step, @NotNull String text) {
        int targets = text.indexOf(HudStep.TARGETS);
        if (targets < 0) return text;
        String oldName = HudMethod.methodPart(step.text().substring(0, step.text().indexOf(HudStep.TARGETS)));
        Set<String> newNames = step.targets().stream().filter(target -> HudMethod.methodPart(target).equals(oldName)).map(this::newName).map(HudMethod::methodPart).collect(Collectors.toSet());
        return newNames.size() == 1 ? text.substring(0, text.lastIndexOf('.', targets) + 1) + newNames.iterator().next() + text.substring(targets) : text;
    }

    /** The targets of a call are sorted by name, so new names can bring them into another order. */
    private static String sortTargets(@NotNull String text) {
        int start = text.indexOf(HudStep.TARGETS);
        if (start < 0) return text;
        String targets = text.substring(start + HudStep.TARGETS.length());
        int end = targets.indexOf(' ', Math.max(0, targets.lastIndexOf(", ") + 2));
        String textures = end < 0 ? "" : targets.substring(end);
        String sorted = Arrays.stream((end < 0 ? targets : targets.substring(0, end)).split(", ")).sorted().collect(Collectors.joining(", "));
        return sorted.equals(text.substring(0, start)) ? sorted + textures : text.substring(0, start) + HudStep.TARGETS + sorted + textures;
    }

    /** A call that names itself as its only target is the same as one without a target. */
    @NotNull
    static HudStep withoutRedundantTarget(@NotNull HudStep step) {
        return step.kind() == HudStep.Kind.CALL ? new HudStep(step.depth(), step.kind(), sortTargets(step.text()), step.details()) : step;
    }

}
