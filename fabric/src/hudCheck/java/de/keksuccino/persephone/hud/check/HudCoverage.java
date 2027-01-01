package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Compares the mapped HUD parts with what the game really draws. It walks through a snapshot the same way the game runs its code, and remembers which rule applies while something gets drawn.
 */
final class HudCoverage {

    /** Applies to things that are no part on purpose. */
    private static final PartMapping.Rule IGNORED = new PartMapping.Rule("", "", List.of());

    private final HudSnapshot snapshot;
    private final PartMapping mapping;
    private final Map<String, Uncovered> uncovered = new LinkedHashMap<>();
    /** The innermost rules that apply in each method. Methods that also run outside of every part have NULL in there. */
    private final Map<String, Set<PartMapping.Rule>> rulesByMethod = new HashMap<>();
    /** The rules that really lead to something that gets drawn. */
    private final Set<PartMapping.Rule> usedRules = new HashSet<>();
    private final Set<String> visited = new HashSet<>();

    HudCoverage(@NotNull HudSnapshot snapshot, @NotNull PartMapping mapping) {
        this.snapshot = snapshot;
        this.mapping = mapping;
        for (String entry : snapshot.entries()) this.walk(snapshot.methods().get(entry), List.of(), new ArrayList<>());
    }

    /**
     * @param active all rules that apply, the innermost one last
     */
    private void walk(@NotNull HudMethod method, @NotNull List<PartMapping.Rule> active, @NotNull List<String> path) {
        if (!this.visited.add(method.name() + active)) return;
        path.add(method.name());
        this.rulesByMethod.computeIfAbsent(method.shortName(), key -> new HashSet<>()).add(active.isEmpty() ? null : active.getLast());
        for (HudStep step : method.steps()) {
            if ((step.kind() == HudStep.Kind.DRAW) || step.isUnclear()) {
                if (active.isEmpty()) this.uncovered.putIfAbsent(path.getLast() + step.toLine(), new Uncovered(step, List.copyOf(path)));
                this.usedRules.addAll(active);
                continue;
            }
            for (String target : step.targets()) {
                List<PartMapping.Rule> activeInTarget = this.enter(target, active);
                for (HudMethod targetMethod : this.snapshot.methodsNamed(target)) this.walk(targetMethod, activeInTarget, path);
            }
        }
        path.removeLast();
    }

    @NotNull
    private List<PartMapping.Rule> enter(@NotNull String method, @NotNull List<PartMapping.Rule> active) {
        if (PartMapping.IGNORED.contains(method)) return List.of(IGNORED);
        List<PartMapping.Rule> result = new ArrayList<>(active);
        for (PartMapping.Rule rule : this.mapping.getRules(method)) if (!result.contains(rule)) result.add(rule);
        return result;
    }

    /**
     * Returns everything that the game draws outside of all mapped parts.
     */
    @NotNull
    List<Uncovered> uncovered() {
        return List.copyOf(this.uncovered.values());
    }

    /**
     * Returns the parts that any overload of a method draws, or an empty set.
     */
    @NotNull
    Set<String> partsOf(@NotNull String method) {
        Set<String> parts = new TreeSet<>();
        for (PartMapping.Rule rule : this.rulesByMethod.getOrDefault(method, Set.of())) if (rule != null) parts.addAll(rule.parts());
        this.mapping.getRules(method).forEach(rule -> parts.addAll(rule.parts()));
        return parts;
    }

    /**
     * True if everything that a method does belongs to a single part. New draw calls in there belong to the same part then, without touching the mapping.
     */
    boolean isInsideParts(@NotNull String method) {
        Set<PartMapping.Rule> rules = this.rulesByMethod.get(method);
        // If a method draws more than one part, somebody has to decide about every new call in it
        return (rules != null) && !rules.contains(null) && rules.stream().allMatch(rule -> rule.parts().size() <= 1);
    }

    boolean hasRule(@NotNull String method) {
        return !this.mapping.getRules(method).isEmpty();
    }

    /**
     * Returns the rules whose code is gone or doesn't draw anything for the HUD anymore, with what is wrong.
     */
    @NotNull
    Map<PartMapping.Rule, String> brokenRules() {
        Map<PartMapping.Rule, String> problems = new LinkedHashMap<>();
        for (PartMapping.Rule rule : this.mapping.rules()) {
            String problem = this.findProblem(rule);
            if (problem != null) problems.put(rule, problem);
        }
        return problems;
    }

    @Nullable
    private String findProblem(@NotNull PartMapping.Rule rule) {
        List<HudMethod> methods = this.snapshot.methodsNamed(rule.method());
        if (methods.isEmpty()) return this.hasOtherMethod(rule) ? null : rule.method() + " doesn't draw anything in the HUD anymore";
        boolean sameClass = methods.stream().anyMatch(method -> method.owner().isEmpty() || rule.owner().isEmpty() || method.owner().equals(rule.owner()));
        if (!sameClass) return "the class of " + rule.method() + " is " + methods.getFirst().owner() + " now";
        return this.usedRules.contains(rule) ? null : "nothing calls " + rule.method() + " anymore";
    }

    /**
     * True if the same class has another method that draws the same part. Some bars have an empty method next to it, where only mods draw something.
     */
    private boolean hasOtherMethod(@NotNull PartMapping.Rule rule) {
        return this.mapping.rules().stream().anyMatch(other -> other.owner().equals(rule.owner()) && other.parts().equals(rule.parts()) && this.usedRules.contains(other));
    }

    /**
     * Something that gets drawn without a rule that applies, with all methods on the way to it.
     */
    record Uncovered(@NotNull HudStep step, @NotNull List<String> path) {

        @NotNull
        String method() {
            return HudMethod.shortName(this.path.getLast());
        }

    }

}
