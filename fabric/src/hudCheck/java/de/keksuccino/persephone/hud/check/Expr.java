package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.tree.analysis.Value;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What is known about one value in the code of a method, in a form that does not change when only the code style changes.<br>
 * Sums are kept as terms and a constant, so {@code x - 91 - 29} and {@code x - 120} are the same thing.
 */
final class Expr implements Value {

    /** More possible values than this, for example in a loop, just become "anything". */
    private static final int MAX_ALTERNATIVES = 3;
    private static final int MAX_TEXT_LENGTH = 70;
    private static final String ANYTHING = "?";

    private final int size;
    /** The parts of a sum with their factors. Empty for constants. */
    private final TreeMap<String, Double> terms;
    private final double constant;
    /** The different values it can have, if the code sets it in multiple places. */
    private final @Nullable Set<String> alternatives;
    /** All textures and sprites this value can stand for, or that are in it. The set of an array or object grows while the code fills it. */
    private final Set<String> textures;
    private final @Nullable String string;
    private final @Nullable Lambda lambda;
    /** The name of a static constant that describes how to draw, like a pipeline. */
    private final boolean named;

    private Expr(int size, @NotNull TreeMap<String, Double> terms, double constant, @Nullable Set<String> alternatives, @NotNull Set<String> textures, @Nullable String string, @Nullable Lambda lambda, boolean named) {
        this.size = size;
        this.terms = terms;
        this.constant = constant;
        this.alternatives = alternatives;
        this.textures = textures;
        this.string = string;
        this.lambda = lambda;
        this.named = named;
    }

    @NotNull
    static Expr constant(int size, double constant) {
        return new Expr(size, new TreeMap<>(), constant, null, Set.of(), null, null, false);
    }

    @NotNull
    static Expr text(int size, @NotNull String text) {
        return text(size, text, Set.of());
    }

    @NotNull
    static Expr text(int size, @NotNull String text, @NotNull Set<String> textures) {
        return new Expr(size, term(text), 0, null, textures, null, null, false);
    }

    @NotNull
    static Expr string(@NotNull String string) {
        return new Expr(1, term('"' + string + '"'), 0, null, Set.of(), string, null, false);
    }

    @NotNull
    static Expr texture(@NotNull String texture) {
        return new Expr(1, term(texture), 0, null, Set.of(texture), null, null, false);
    }

    @NotNull
    static Expr named(@NotNull String name) {
        return new Expr(1, term(name), 0, null, Set.of(), null, null, true);
    }

    @NotNull
    static Expr lambda(@NotNull Lambda lambda) {
        return new Expr(1, term("lambda"), 0, null, Set.of(), null, lambda, false);
    }

    /** A new array or object. Its textures get added while the code fills it. */
    @NotNull
    static Expr container(@NotNull String text) {
        return text(1, text, new TreeSet<>());
    }

    @NotNull
    static Expr anything(int size, @NotNull Set<String> textures) {
        return text(size, ANYTHING, textures);
    }

    private static TreeMap<String, Double> term(@NotNull String text) {
        TreeMap<String, Double> terms = new TreeMap<>();
        terms.put(text.length() > MAX_TEXT_LENGTH ? ANYTHING : text, 1.0);
        return terms;
    }

    @NotNull
    Expr plus(@NotNull Expr other, int factor) {
        if (this.string != null || other.string != null) return text(this.size, ANYTHING);
        TreeMap<String, Double> sum = new TreeMap<>(this.terms);
        other.terms.forEach((text, count) -> sum.merge(text, count * factor, (a, b) -> a + b == 0 ? null : Double.valueOf(a + b)));
        Expr result = new Expr(this.size, sum, this.constant + other.constant * factor, null, Set.of(), null, null, false);
        // An unknown value plus a number is still just an unknown value.
        boolean unknown = sum.size() == 1 && sum.containsKey(ANYTHING);
        return unknown || result.toString().length() > MAX_TEXT_LENGTH ? text(this.size, ANYTHING) : result;
    }

    @NotNull
    Expr times(@NotNull Expr other) {
        if (other.isConstant()) return this.scaled(other.constant);
        if (this.isConstant()) return other.scaled(this.constant);
        List<String> factors = new ArrayList<>(List.of(this.grouped(), other.grouped()));
        factors.sort(null);
        return text(this.size, String.join("*", factors));
    }

    private Expr scaled(double factor) {
        if (factor == 0) return constant(this.size, 0);
        TreeMap<String, Double> scaled = new TreeMap<>();
        this.terms.forEach((text, count) -> scaled.put(text, count * factor));
        return new Expr(this.size, scaled, this.constant * factor, null, Set.of(), null, null, false);
    }

    /** Divides whole numbers, which drops the rest. */
    @NotNull
    Expr wholeDivision(@NotNull Expr other) {
        if (this.isConstant() && other.isConstant() && other.constant != 0) return constant(this.size, (long) this.constant / (long) other.constant);
        return this.operation("/", other);
    }

    @NotNull
    Expr operation(@NotNull String operator, @NotNull Expr other) {
        return text(this.size, this.grouped() + operator + other.grouped());
    }

    @NotNull
    Expr withSize(int size) {
        return size == this.size ? this : new Expr(size, this.terms, this.constant, this.alternatives, this.textures, this.string, this.lambda, this.named);
    }

    /** Joins the values that different branches of the code put into the same variable. */
    @NotNull
    Expr merge(@NotNull Expr other) {
        if (this.equals(other)) return this;
        Set<String> textures = this.textures.equals(other.textures) ? this.textures : union(this.textures, other.textures);
        if (this.isAnything() || other.isAnything()) return this.isAnything() && textures.equals(this.textures) ? this : anything(this.size, textures);
        Set<String> alternatives = new TreeSet<>(this.alternatives());
        alternatives.addAll(other.alternatives());
        // Alternatives in alternatives come from loops. They are unreadable, and change with every little edit of the code.
        if (alternatives.size() > MAX_ALTERNATIVES || alternatives.stream().anyMatch(value -> value.contains("{") || value.contains(ANYTHING))) return anything(this.size, textures);
        String text = "{" + String.join("|", alternatives) + "}";
        if (text.length() > MAX_TEXT_LENGTH) return anything(this.size, textures);
        return new Expr(this.size, term(text), 0, alternatives, textures, null, null, false);
    }

    static Set<String> union(@NotNull Set<String> first, @NotNull Set<String> second) {
        if (second.isEmpty()) return first;
        if (first.isEmpty()) return second;
        Set<String> union = new TreeSet<>(first);
        union.addAll(second);
        return union;
    }

    private Set<String> alternatives() {
        if (this.alternatives != null) return this.alternatives;
        Set<String> single = new LinkedHashSet<>();
        single.add(this.toString());
        return single;
    }

    boolean isConstant() {
        return this.terms.isEmpty();
    }

    /** If nothing is known about the value itself. Its textures can still be known. */
    boolean isAnything() {
        return this.terms.size() == 1 && this.constant == 0 && this.terms.containsKey(ANYTHING);
    }

    boolean isNamed() {
        return this.named;
    }

    @Nullable
    String string() {
        return this.string;
    }

    @Nullable
    Lambda lambda() {
        return this.lambda;
    }

    @NotNull
    Set<String> textures() {
        return this.textures;
    }

    /** Remembers a texture that the code puts into this array or object. */
    void add(@NotNull Set<String> textures) {
        if (this.textures instanceof TreeSet<String> own) own.addAll(textures);
    }

    private String grouped() {
        String text = this.toString();
        boolean single = (this.terms.size() == 1 && this.constant == 0 && this.terms.firstEntry().getValue() == 1) || (this.isConstant() && this.constant >= 0);
        return single ? text : "(" + text + ")";
    }

    @Override
    public int getSize() {
        return this.size;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        return other instanceof Expr expr && this.size == expr.size && this.constant == expr.constant && this.terms.equals(expr.terms) && this.textures.equals(expr.textures);
    }

    @Override
    public int hashCode() {
        return this.terms.hashCode() * 31 + Double.hashCode(this.constant);
    }

    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        this.terms.forEach((term, count) -> {
            if (count < 0) text.append('-');
            else if (!text.isEmpty()) text.append('+');
            if (Math.abs(count) != 1) text.append(number(Math.abs(count))).append('*');
            text.append(term);
        });
        if (this.constant == 0 && !text.isEmpty()) return text.toString();
        if (this.constant >= 0 && !text.isEmpty()) text.append('+');
        return text.append(number(this.constant)).toString();
    }

    private static String number(double value) {
        if (value != Math.rint(value)) return Float.toString((float) value);
        // Numbers this big are colors, and nobody can read them as decimals.
        if (Math.abs(value) > 0xFFFFF && Math.abs(value) <= 0xFFFFFFFFL) return String.format("#%08X", (int) (long) value);
        return Long.toString((long) value);
    }

}
