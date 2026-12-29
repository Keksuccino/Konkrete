package de.keksuccino.persephone.media.subtitle.shape.script;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits text into syllables with the help of a grammar. The specifications of the complex scripts describe syllables as regular expressions over categories of characters. This class turns them into a
 * state machine, which reads every character only once.<br><br>
 *
 * Expressions consist of names, which stand for a category or for another expression, and of <code>( ) | ? *</code>, with their usual meaning.
 */
final class SyllableGrammar {

    private static final int DEAD = 0;
    private static final int START = 1;

    private final int categoryCount;
    /** For every state and category the next state. */
    private final short[] transitions;
    /** For every state the rule that is complete there, or -1. */
    private final byte[] completedRules;

    /**
     * @param categories The names of the categories at the index of their number. Null for unused numbers.
     * @param definitions Name and expression in turns.
     * @param rules The expressions for the syllables. The longest match wins, and the first of them if several have the same length.
     */
    SyllableGrammar(String[] categories, String[] definitions, String[] rules) {
        this.categoryCount = categories.length;
        Compiler compiler = new Compiler(categories, definitions);
        int[] ends = new int[rules.length];
        int start = compiler.addState();
        for (int i = 0; i < rules.length; i++) {
            ends[i] = compiler.compile(rules[i], start);
        }
        // Subset construction: every state of the result stands for a set of states that the expressions can be in
        Map<BitSet, Integer> numbers = new HashMap<>();
        List<BitSet> sets = new ArrayList<>();
        List<short[]> table = new ArrayList<>();
        BitSet empty = new BitSet();
        BitSet first = new BitSet();
        first.set(start);
        compiler.close(first);
        numbers.put(empty, DEAD);
        numbers.put(first, START);
        sets.add(empty);
        sets.add(first);
        for (int i = 0; i < sets.size(); i++) {
            short[] row = new short[this.categoryCount];
            for (int category = 0; category < this.categoryCount; category++) {
                BitSet next = compiler.advance(sets.get(i), category);
                Integer number = numbers.get(next);
                if (number == null) {
                    number = sets.size();
                    numbers.put(next, number);
                    sets.add(next);
                }
                row[category] = number.shortValue();
            }
            table.add(row);
        }
        this.transitions = new short[sets.size() * this.categoryCount];
        this.completedRules = new byte[sets.size()];
        for (int i = 0; i < sets.size(); i++) {
            System.arraycopy(table.get(i), 0, this.transitions, i * this.categoryCount, this.categoryCount);
            this.completedRules[i] = -1;
            for (int rule = rules.length - 1; rule >= 0; rule--) {
                if (sets.get(i).get(ends[rule])) {
                    this.completedRules[i] = (byte) rule;
                }
            }
        }
    }

    /**
     * Finds the longest syllable that starts at a character.
     *
     * @return The number of the rule in the lowest 4 bits, and the end of the syllable above. -1 if no rule matches.
     */
    int match(int[] categories, int start, int end) {
        int result = -1;
        int state = START;
        for (int i = start; i < end; i++) {
            state = this.transitions[state * this.categoryCount + categories[i]];
            if (state == DEAD) {
                break;
            }
            if (this.completedRules[state] >= 0) {
                result = i + 1 << 4 | this.completedRules[state];
            }
        }
        return result;
    }

    /**
     * Turns expressions into states with transitions, where several transitions can be possible at the same time, and some don't need a character.
     */
    private static final class Compiler {

        private final Map<String, Integer> categories = new HashMap<>();
        private final Map<String, String> definitions = new HashMap<>();
        /** The transitions without a character. */
        private final List<List<Integer>> jumps = new ArrayList<>();
        /** The only transition with a character of a state: its category, or -1, and the target. */
        private int[] stepCategories = new int[64];
        private int[] stepTargets = new int[64];
        private String expression;
        private int position;

        private Compiler(String[] categories, String[] definitions) {
            for (int i = 0; i < categories.length; i++) {
                if (categories[i] != null) {
                    this.categories.put(categories[i], i);
                }
            }
            for (int i = 0; i < definitions.length; i += 2) {
                this.definitions.put(definitions[i], definitions[i + 1]);
            }
        }

        private int addState() {
            int state = this.jumps.size();
            this.jumps.add(new ArrayList<>(2));
            if (state == this.stepCategories.length) {
                this.stepCategories = Arrays.copyOf(this.stepCategories, state * 2);
                this.stepTargets = Arrays.copyOf(this.stepTargets, state * 2);
            }
            this.stepCategories[state] = -1;
            return state;
        }

        /**
         * @return The state after a match.
         */
        private int compile(String expression, int start) {
            String outerExpression = this.expression;
            int outerPosition = this.position;
            this.expression = expression;
            this.position = 0;
            int end = this.readAlternatives(start);
            this.expression = outerExpression;
            this.position = outerPosition;
            return end;
        }

        private char peek() {
            while (this.position < this.expression.length() && this.expression.charAt(this.position) == ' ') {
                this.position++;
            }
            return (this.position < this.expression.length()) ? this.expression.charAt(this.position) : ')';
        }

        private int readAlternatives(int start) {
            int end = this.addState();
            while (true) {
                int branch = this.addState();
                this.jumps.get(start).add(branch);
                this.jumps.get(this.readSequence(branch)).add(end);
                if (this.peek() != '|') {
                    return end;
                }
                this.position++;
            }
        }

        private int readSequence(int start) {
            int state = start;
            while (this.peek() != ')' && this.peek() != '|') {
                state = this.readRepeated(state);
            }
            return state;
        }

        private int readRepeated(int start) {
            int end = this.readItem(start);
            char operator = this.peek();
            if (operator == '?') {
                this.position++;
                this.jumps.get(start).add(end);
            } else if (operator == '*') {
                this.position++;
                this.jumps.get(start).add(end);
                this.jumps.get(end).add(start);
                // Without another state, everything behind it could go back into the loop
                int exit = this.addState();
                this.jumps.get(end).add(exit);
                return exit;
            }
            return end;
        }

        private int readItem(int start) {
            // Loops and optional parts must not share their first state with the item before them
            int state = this.addState();
            this.jumps.get(start).add(state);
            if (this.peek() == '(') {
                this.position++;
                int end = this.readAlternatives(state);
                this.position++;
                return end;
            }
            int nameStart = this.position;
            while (this.position < this.expression.length() && Character.isJavaIdentifierPart(this.expression.charAt(this.position))) {
                this.position++;
            }
            String name = this.expression.substring(nameStart, this.position);
            Integer category = this.categories.get(name);
            if (category == null) {
                return this.compile(this.definitions.get(name), state);
            }
            int end = this.addState();
            this.stepCategories[state] = category;
            this.stepTargets[state] = end;
            return end;
        }

        /**
         * Adds all states that can get reached without a character.
         */
        private void close(BitSet states) {
            int[] open = states.stream().toArray();
            int count = open.length;
            while (count > 0) {
                for (int target : this.jumps.get(open[--count])) {
                    if (!states.get(target)) {
                        states.set(target);
                        if (count == open.length) {
                            open = Arrays.copyOf(open, count * 2 + 8);
                        }
                        open[count++] = target;
                    }
                }
            }
        }

        private BitSet advance(BitSet states, int category) {
            BitSet result = new BitSet();
            for (int state = states.nextSetBit(0); state >= 0; state = states.nextSetBit(state + 1)) {
                if (this.stepCategories[state] == category) {
                    result.set(this.stepTargets[state]);
                }
            }
            this.close(result);
            return result;
        }

    }

}
