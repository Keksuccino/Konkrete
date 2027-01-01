package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/** Finds out which method of the old version is which method of the new one, even if it has another name, another class or other parameters. */
final class MethodMatcher {

    /** How much of their drawing two methods need to have in common to be the same method with another name. */
    private static final double SAME_METHOD = 0.6;
    /** What the same name is worth when two methods get compared. Alone, it is not enough to win against a method with the same content. */
    private static final double SAME_NAME = 0.3;
    /** What a similar name is worth, like {@code renderTitle} and {@code extractTitle}. */
    private static final double SIMILAR_NAME = 0.25;

    record Pair(@NotNull HudMethod before, @NotNull HudMethod after) {}

    private final Renames renames = new Renames();
    private final List<Pair> pairs = new ArrayList<>();
    private final List<HudMethod> gone = new ArrayList<>();
    private final Map<String, HudMethod> added = new TreeMap<>();

    MethodMatcher(@NotNull HudSnapshot before, @NotNull HudSnapshot after) {
        this.added.putAll(after.methods());
        for (HudMethod method : before.methods().values()) {
            HudMethod same = this.added.get(method.name());
            if (same == null) this.gone.add(method);
            else this.pair(method, same);
        }
        // Every found pair tells the new name of a method, and that makes the methods that call it look more alike. So this runs until it finds nothing anymore.
        while (this.pairBest());
        // What is left has nothing in common but the name.
        for (HudMethod method : new ArrayList<>(this.gone)) {
            this.added.values().stream().filter(other -> other.shortName().equals(method.shortName())).findFirst().ifPresent(other -> this.pair(method, other));
        }
    }

    private void pair(@NotNull HudMethod method, @NotNull HudMethod other) {
        this.gone.remove(method);
        this.added.remove(other.name());
        this.pairs.add(new Pair(method, other));
        this.renames.addMethod(method, other);
    }

    private boolean pairBest() {
        HudMethod bestMethod = null;
        HudMethod bestOther = null;
        double best = 0;
        for (HudMethod method : this.gone) {
            for (HudMethod other : this.added.values()) {
                double score = this.similarity(method, other);
                if (score < SAME_METHOD || score <= best) continue;
                best = score;
                bestMethod = method;
                bestOther = other;
            }
        }
        if (bestMethod == null) return false;
        this.pair(bestMethod, bestOther);
        return true;
    }

    /** Compares what two methods do, without the things that often get renamed. */
    private double similarity(@NotNull HudMethod method, @NotNull HudMethod other) {
        List<HudStep> steps = new ArrayList<>(method.structure());
        List<HudStep> otherSteps = other.structure();
        int total = Math.max(steps.size(), otherSteps.size());
        if (total == 0) return 0;
        int same = 0;
        boolean telling = false;
        for (HudStep otherStep : otherSteps) {
            String print = fingerprint(otherStep, Function.identity());
            HudStep step = steps.stream().filter(candidate -> fingerprint(candidate, this.renames::newName).equals(print) || sameDetails(candidate, otherStep)).findFirst().orElse(null);
            if (step == null) continue;
            steps.remove(step);
            same++;
            // Many methods do nothing but call some "render", so only a call of the very same method counts.
            boolean sameCall = step.kind() == HudStep.Kind.CALL && step.targets().stream().map(this.renames::newName).toList().equals(otherStep.targets());
            // Plain rectangles and texts are only enough to recognize a method in the same class.
            telling |= print.contains("/") || sameCall || step.kind() == HudStep.Kind.DRAW && !otherStep.details().isEmpty() && method.className().equals(other.className());
        }
        double content = (double) same / total;
        if (HudMethod.methodPart(method.shortName()).equals(HudMethod.methodPart(other.shortName()))) return content + SAME_NAME;
        if (content > 0 && nameWithoutVerb(method).equals(nameWithoutVerb(other))) return content + SIMILAR_NAME;
        // Without a texture or a call in common, short methods look alike by accident.
        return telling || total >= 5 ? content : 0;
    }

    /** Two draw calls with the same position, size and text are the same, even if the draw method got another name. */
    private static boolean sameDetails(@NotNull HudStep first, @NotNull HudStep second) {
        return first.kind() == HudStep.Kind.DRAW && second.kind() == HudStep.Kind.DRAW && first.details().equals(second.details()) && first.details().contains(",") && first.textures().equals(second.textures());
    }

    /** Gets the class and name of a method without the first word, because {@code render} became {@code extract} once, and something like that can happen again. */
    private static String nameWithoutVerb(@NotNull HudMethod method) {
        return method.className() + "." + HudMethod.methodPart(method.shortName()).replaceFirst("^[a-z]+", "");
    }

    private static String fingerprint(@NotNull HudStep step, @NotNull Function<String, String> names) {
        if (step.kind() == HudStep.Kind.CALL) return "call " + (step.targets().isEmpty() ? step.text() : step.targets().stream().map(names).map(HudMethod::methodPart).distinct().sorted().toList());
        // The class in front of a field or method can have another name now.
        return step.kind().id + Renames.CLASS.matcher(Renames.PIPELINE.matcher(step.text()).replaceAll("")).replaceAll("");
    }

    @NotNull
    Renames renames() {
        return this.renames;
    }

    @NotNull
    List<Pair> pairs() {
        return this.pairs;
    }

    /** Gets the methods of the old version that have no counterpart in the new one. */
    @NotNull
    List<HudMethod> gone() {
        return this.gone;
    }

    /** Gets the methods of the new version that have no counterpart in the old one. */
    @NotNull
    List<HudMethod> added() {
        return List.copyOf(this.added.values());
    }

}
