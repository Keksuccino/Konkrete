package de.keksuccino.persephone.parameter;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A sentence that shows in one line what something does with its parameters, for example {@code {entity} is within {radius} blocks}. Made for lists and rows in user interfaces, which can turn every
 * {@link Slot} into an own control or into colored text, and for logs, see {@link #format}.
 *
 * <ul>
 *     <li><code>{radius}</code> is a slot for the parameter with that name.</li>
 *     <li>{@code [not]} highlights the words in the brackets, so nobody misses that they turn the meaning of the sentence around. There can be slots between the words, but they stay normal slots.
 *     Brackets can't be in other brackets.</li>
 *     <li>A backslash in front of a brace, a bracket or another backslash makes it a normal character. That doesn't work in the names of slots.</li>
 * </ul>
 *
 * <p>Sentences come from the language files, so mistakes in them never throw an exception. Everything without an end and everything empty, like <code>{radius</code> or {@code []}, stays in the text.</p>
 *
 * <p>Instances never change and work in every thread. They don't follow the language of the game, so create a new one when the user interface gets rebuilt.</p>
 */
public final class ParameterSentence {

    private static final String ESCAPABLE_CHARACTERS = "{}[]\\";

    private final List<Part> parts;
    private final List<String> parameterNames;

    private ParameterSentence(@NotNull List<Part> parts) {
        this.parts = List.copyOf(parts);
        List<String> names = new ArrayList<>();
        for (Part part : this.parts) {
            if (part instanceof Slot slot) names.add(slot.parameterName());
        }
        this.parameterNames = List.copyOf(names);
    }

    // ---------------------------------------- Creating ----------------------------------------

    /**
     * Reads a sentence, for example {@code {biome} is [not] the biome of the player}. Works with every text, see the class comment.
     */
    @NotNull
    public static ParameterSentence parse(@NotNull String text) {
        List<Part> parts = new ArrayList<>();
        StringBuilder words = new StringBuilder();
        boolean highlighted = false;
        int length = text.length();
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            int slotEnd = (c == '{') ? findSlotEnd(text, i) : -1;
            if (isEscape(text, i)) {
                i++;
                words.append(text.charAt(i));
            } else if (slotEnd >= 0) {
                addWords(parts, words, highlighted);
                parts.add(new Slot(text.substring(i + 1, slotEnd)));
                i = slotEnd;
            } else if (highlighted ? (c == ']') : ((c == '[') && hasHighlightEnd(text, i))) {
                addWords(parts, words, highlighted);
                highlighted = !highlighted;
            } else {
                words.append(c);
            }
        }
        addWords(parts, words, highlighted);
        return new ParameterSentence(parts);
    }

    /**
     * Creates a simple sentence for everything that has no own one. It's the name, followed by all parameters that aren't {@linkplain Parameter#isHidden() hidden}, for example
     * {@code Is Language: {language}}.
     *
     * @param name Never gets parsed, so it can have braces and brackets in it.
     */
    @NotNull
    public static ParameterSentence of(@NotNull String name, @NotNull ParameterList parameters) {
        List<Part> parts = new ArrayList<>();
        String separator = ": ";
        add(parts, new Text(name, false));
        for (Parameter parameter : parameters) {
            if (parameter.isHidden()) continue;
            add(parts, new Text(separator, false));
            add(parts, new Slot(parameter.getName()));
            separator = ", ";
        }
        return new ParameterSentence(parts);
    }

    /**
     * Creates a new sentence that starts with another one, for example with a highlighted {@code Not:}. Nothing gets added between them, so the prefix has to end with a space if there should be one.
     */
    @NotNull
    public ParameterSentence withPrefix(@NotNull ParameterSentence prefix) {
        List<Part> parts = new ArrayList<>(prefix.parts);
        for (Part part : this.parts) add(parts, part);
        return new ParameterSentence(parts);
    }

    private static void addWords(@NotNull List<Part> parts, @NotNull StringBuilder words, boolean highlighted) {
        add(parts, new Text(words.toString(), highlighted));
        words.setLength(0);
    }

    /**
     * Leaves out empty texts, and makes one text out of two neighbors that look the same.
     */
    private static void add(@NotNull List<Part> parts, @NotNull Part part) {
        if (part instanceof Text(String text, boolean highlighted)) {
            if (text.isEmpty()) return;
            if (!parts.isEmpty() && (parts.getLast() instanceof Text previous) && (previous.highlighted() == highlighted)) {
                parts.set(parts.size() - 1, new Text(previous.text() + text, highlighted));
                return;
            }
        }
        parts.add(part);
    }

    private static boolean isEscape(@NotNull String text, int index) {
        return (text.charAt(index) == '\\') && ((index + 1) < text.length()) && (ESCAPABLE_CHARACTERS.indexOf(text.charAt(index + 1)) >= 0);
    }

    /**
     * @param start The index of the opening brace.
     * @return The index of the closing brace, or -1 if the slot is empty or has no end. It also has no end if another slot starts before it.
     */
    private static int findSlotEnd(@NotNull String text, int start) {
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') return -1;
            if (c == '}') return (i > (start + 1)) ? i : -1;
        }
        return -1;
    }

    /**
     * @param start The index of the opening bracket.
     * @return False if there is nothing in the brackets, or if there is no closing one before the next opening one.
     */
    private static boolean hasHighlightEnd(@NotNull String text, int start) {
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[') return false;
            if (c == ']') return i > (start + 1);
            if (c == '{') {
                // The names of slots can have brackets in them
                i = Math.max(i, findSlotEnd(text, i));
            } else if (isEscape(text, i)) {
                i++;
            }
        }
        return false;
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * @return All texts and slots in their order. Two texts only stand next to each other if one of them is highlighted. The list can't get changed.
     */
    @NotNull
    public List<Part> getParts() {
        return this.parts;
    }

    /**
     * @return The names of all slots in their order, more than once if there are multiple slots for the same parameter. The list can't get changed.
     */
    @NotNull
    public List<String> getParameterNames() {
        return this.parameterNames;
    }

    /**
     * Finds slots whose parameter doesn't exist, mostly because of a typo in a translation. {@linkplain Parameter#getLegacyNames() Legacy names} are fine.
     *
     * @return A new list with every unknown name once.
     */
    @NotNull
    public List<String> findUnknownNames(@NotNull ParameterList parameters) {
        List<String> unknownNames = new ArrayList<>();
        for (String name : this.parameterNames) {
            if ((parameters.get(name) == null) && !unknownNames.contains(name)) unknownNames.add(name);
        }
        return unknownNames;
    }

    /**
     * Turns the sentence into plain text, for example {@code Zombie is within 5 blocks}. Every slot becomes what {@link ParameterList#getDisplayText} returns for its parameter. The ones without a
     * parameter stay there with their braces, so users can see what's wrong.
     */
    @NotNull
    public String format(@NotNull ParameterList parameters, @NotNull ParameterValues values) {
        StringBuilder sentence = new StringBuilder();
        for (Part part : this.parts) {
            switch (part) {
                case Text text -> sentence.append(text.text());
                case Slot slot -> {
                    Parameter parameter = parameters.get(slot.parameterName());
                    if (parameter != null) {
                        sentence.append(parameters.getDisplayText(parameter, values));
                    } else {
                        sentence.append('{').append(slot.parameterName()).append('}');
                    }
                }
            }
        }
        return sentence.toString();
    }

    @Override
    public boolean equals(Object other) {
        return (other instanceof ParameterSentence sentence) && this.parts.equals(sentence.parts);
    }

    @Override
    public int hashCode() {
        return this.parts.hashCode();
    }

    @Override
    @NotNull
    public String toString() {
        return this.parts.toString();
    }

    /**
     * Either some words or the place for the value of a parameter.
     */
    public sealed interface Part permits Text, Slot {
    }

    /**
     * @param text Never empty. Has all spaces that should be around it.
     * @param highlighted If it stood in square brackets, which mark the words that turn the meaning of the sentence around.
     */
    public record Text(@NotNull String text, boolean highlighted) implements Part {

        public Text {
            Objects.requireNonNull(text);
        }

    }

    /**
     * @param parameterName There doesn't have to be a parameter with that name, and it can also be a legacy name. {@link ParameterList#get(String)} finds the right one.
     */
    public record Slot(@NotNull String parameterName) implements Part {

        public Slot {
            Objects.requireNonNull(parameterName);
        }

    }

}
