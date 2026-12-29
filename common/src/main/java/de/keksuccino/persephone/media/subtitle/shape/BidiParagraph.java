package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import java.util.Arrays;

/**
 * Finds out for every character of a paragraph if it gets read from left to right or from right to left. The result is one level per character: even levels go from left to right, odd ones from right
 * to left, and higher levels are parts inside of other parts, like a number in a Hebrew sentence. Always use this class through {@link BidiText}.<br><br>
 *
 * It's an implementation of the Unicode Bidirectional Algorithm (UAX #9). The methods have the order of the specification, and the numbers of its rules in their docs. The rules for single lines are
 * in {@link BidiText#reorder(int[], int, int, int, byte[], int[])}.<br><br>
 *
 * Some words of the specification: invisible control characters can start a part of the text that has its own direction. An embedding only sets the direction of the part, an override also forces it
 * on every character, and an isolate has no influence on the text around it.<br><br>
 *
 * One object gets used for many paragraphs, and every call overwrites its arrays. So it's not thread-safe.
 */
final class BidiParagraph {

    /** The highest level that control characters can cause. The ones that would go above it get ignored. It's max_depth in the specification. */
    private static final int MAX_DEPTH = 125;
    /** Rule N0 stops when more brackets than that are open at the same time. */
    private static final int MAX_OPEN_BRACKETS = 63;

    /** The types of characters, which are the values of {@link Character#getDirectionality(int)}. */
    private static final byte L = Character.DIRECTIONALITY_LEFT_TO_RIGHT;
    private static final byte R = Character.DIRECTIONALITY_RIGHT_TO_LEFT;
    private static final byte AL = Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC;
    private static final byte EN = Character.DIRECTIONALITY_EUROPEAN_NUMBER;
    private static final byte ES = Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR;
    private static final byte ET = Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR;
    private static final byte AN = Character.DIRECTIONALITY_ARABIC_NUMBER;
    private static final byte CS = Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR;
    private static final byte NSM = Character.DIRECTIONALITY_NONSPACING_MARK;
    private static final byte BN = Character.DIRECTIONALITY_BOUNDARY_NEUTRAL;
    private static final byte B = Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR;
    private static final byte S = Character.DIRECTIONALITY_SEGMENT_SEPARATOR;
    private static final byte WS = Character.DIRECTIONALITY_WHITESPACE;
    private static final byte ON = Character.DIRECTIONALITY_OTHER_NEUTRALS;
    private static final byte LRE = Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING;
    private static final byte LRO = Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE;
    private static final byte RLE = Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING;
    private static final byte RLO = Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE;
    private static final byte PDF = Character.DIRECTIONALITY_POP_DIRECTIONAL_FORMAT;
    private static final byte LRI = Character.DIRECTIONALITY_LEFT_TO_RIGHT_ISOLATE;
    private static final byte RLI = Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE;
    private static final byte FSI = Character.DIRECTIONALITY_FIRST_STRONG_ISOLATE;
    private static final byte PDI = Character.DIRECTIONALITY_POP_DIRECTIONAL_ISOLATE;

    private int[] codepoints;
    /** Index of the paragraph in the codepoints. All other indices start at 0 with the paragraph. */
    private int start;
    private int length;
    private byte paragraphLevel;
    /** The types as they are in the text. */
    private byte[] originalTypes = new byte[64];
    /** The types while the rules change them. */
    private byte[] types = new byte[64];
    private byte[] levels = new byte[64];
    /** For every character that starts an isolate the index of the one that ends it, which is called PDI. -1 if the isolate never ends, and for all other characters. */
    private int[] matchingPdis = new int[64];
    private boolean[] visited = new boolean[64];
    /** The indices of the characters of the isolating run sequence that gets resolved right now, see {@link #resolveSequences(boolean)}. */
    private int[] sequence = new int[64];
    private int sequenceLength;
    /**
     * The embeddings, overrides and isolates that are open at a character: their level, the type that an override forces on all characters (or ON), and if it's an isolate. It's the directional status
     * stack of the specification.
     */
    private final byte[] stackLevels = new byte[MAX_DEPTH + 2];
    private final byte[] stackOverrides = new byte[MAX_DEPTH + 2];
    private final boolean[] stackIsolates = new boolean[MAX_DEPTH + 2];
    /** The open brackets of rule N0 as positions in the sequence, used as a stack. The pairs are in {@link #closingBrackets}. */
    private final int[] openBrackets = new int[MAX_OPEN_BRACKETS];
    /**
     * For every position in the sequence with an opening bracket the position of the closing one, otherwise 0. {@link #resolveWeakTypes(byte)} uses the array for something else before that, so it has
     * to be cleared before the brackets of every sequence.
     */
    private int[] closingBrackets = new int[64];

    /**
     * If a character can cause levels above 0 in a paragraph that goes from left to right.
     */
    static boolean raisesLevel(int codepoint) {
        return switch (getType(codepoint)) {
            case R, AL, AN, LRE, LRO, RLE, RLO, LRI, RLI, FSI -> true;
            default -> false;
        };
    }

    /**
     * If a character at the end of a line gets the level of the paragraph (rule L1).
     */
    static boolean isTrailing(int codepoint) {
        byte type = getType(codepoint);
        return type == WS || type == B || type == S || isRemoved(type) || isIsolate(type) || type == PDI;
    }

    private static byte getType(int codepoint) {
        byte type = Character.getDirectionality(codepoint);
        return (type == Character.DIRECTIONALITY_UNDEFINED) ? L : type;
    }

    /**
     * Rule X9: these characters don't take part in any later rule.
     */
    private static boolean isRemoved(byte type) {
        return type == BN || type == LRE || type == LRO || type == RLE || type == RLO || type == PDF;
    }

    private static boolean isIsolate(byte type) {
        return type == LRI || type == RLI || type == FSI;
    }

    private static boolean isNeutral(byte type) {
        return type == ON || type == WS || type == B || type == S || isIsolate(type) || type == PDI;
    }

    /**
     * Does the work for {@link BidiText#getLevels(int[], int, int, boolean, boolean, byte[])}, which has the same parameters and the same result. Text without anything from right to left doesn't need
     * it.
     */
    int getLevels(int[] codepoints, int start, int end, boolean automatic, boolean brackets, byte[] target) {
        this.codepoints = codepoints;
        this.start = start;
        this.length = end - start;
        this.ensureCapacity(this.length);
        for (int i = 0; i < this.length; i++) {
            this.originalTypes[i] = getType(codepoints[start + i]);
        }
        System.arraycopy(this.originalTypes, 0, this.types, 0, this.length);
        this.findMatchingPdis();
        this.paragraphLevel = (byte) ((automatic && this.findFirstStrong(0, this.length) == R) ? 1 : 0);
        this.resolveExplicitLevels();
        this.resolveSequences(brackets);
        this.resetSeparators();
        System.arraycopy(this.levels, 0, target, start, this.length);
        return this.paragraphLevel;
    }

    private void ensureCapacity(int length) {
        if (length > this.types.length) {
            int size = Math.max(length, this.types.length * 2);
            this.originalTypes = new byte[size];
            this.types = new byte[size];
            this.levels = new byte[size];
            this.matchingPdis = new int[size];
            this.visited = new boolean[size];
            this.sequence = new int[size];
            this.closingBrackets = new int[size];
        }
    }

    /**
     * Finds the character that ends every isolate, for {@link #matchingPdis} (definition BD9). Uses the sequence array as the stack of open isolates.
     */
    private void findMatchingPdis() {
        int open = 0;
        for (int i = 0; i < this.length; i++) {
            byte type = this.originalTypes[i];
            this.matchingPdis[i] = -1;
            if (isIsolate(type)) {
                this.sequence[open++] = i;
            } else if (type == PDI && open > 0) {
                this.matchingPdis[this.sequence[--open]] = i;
            } else if (type == B) {
                open = 0;
            }
        }
    }

    /**
     * Rules P2 and P3: the direction of the first letter that isn't in an isolate. ON if there is none.
     */
    private byte findFirstStrong(int from, int to) {
        for (int i = from; i < to; i++) {
            byte type = this.originalTypes[i];
            if (type == L) {
                return L;
            }
            if (type == R || type == AL) {
                return R;
            }
            if (isIsolate(type)) {
                if (this.matchingPdis[i] < 0) {
                    return ON;
                }
                i = this.matchingPdis[i];
            }
        }
        return ON;
    }

    /**
     * Gives every character the level that the control characters for embeddings, overrides and isolates ask for, and the type that an override forces on it (rules X1 to X8).
     */
    private void resolveExplicitLevels() {
        int depth = 0;
        this.stackLevels[0] = this.paragraphLevel;
        this.stackOverrides[0] = ON;
        this.stackIsolates[0] = false;
        int overflowIsolates = 0;
        int overflowEmbeddings = 0;
        int validIsolates = 0;
        for (int i = 0; i < this.length; i++) {
            byte type = this.types[i];
            byte level = this.stackLevels[depth];
            byte override = this.stackOverrides[depth];
            this.levels[i] = level;
            if (type == B) {
                this.levels[i] = this.paragraphLevel;
            } else if (type == PDF) {
                if (overflowIsolates == 0) {
                    if (overflowEmbeddings > 0) {
                        overflowEmbeddings--;
                    } else if (depth > 0 && !this.stackIsolates[depth]) {
                        depth--;
                    }
                }
            } else if (type == PDI) {
                if (overflowIsolates > 0) {
                    overflowIsolates--;
                } else if (validIsolates > 0) {
                    overflowEmbeddings = 0;
                    while (!this.stackIsolates[depth]) {
                        depth--;
                    }
                    depth--;
                    validIsolates--;
                }
                this.levels[i] = this.stackLevels[depth];
                if (this.stackOverrides[depth] != ON) {
                    this.types[i] = this.stackOverrides[depth];
                }
            } else if (isIsolate(type) || isRemoved(type) && type != BN) {
                boolean isolate = isIsolate(type);
                boolean rightToLeft = type == RLE || type == RLO || type == RLI || type == FSI && this.findFirstStrong(i + 1, (this.matchingPdis[i] < 0) ? this.length : this.matchingPdis[i]) == R;
                if (isolate && override != ON) {
                    this.types[i] = override;
                }
                int newLevel = rightToLeft ? level + 1 | 1 : (level + 2) & ~1;
                if (newLevel <= MAX_DEPTH && overflowIsolates == 0 && overflowEmbeddings == 0) {
                    depth++;
                    this.stackLevels[depth] = (byte) newLevel;
                    this.stackOverrides[depth] = (type == RLO) ? R : (type == LRO) ? L : ON;
                    this.stackIsolates[depth] = isolate;
                    if (isolate) {
                        validIsolates++;
                    }
                } else if (isolate) {
                    overflowIsolates++;
                } else if (overflowIsolates == 0) {
                    overflowEmbeddings++;
                }
            } else if (type != BN && override != ON) {
                this.types[i] = override;
            }
        }
    }

    /**
     * Finds out the direction of everything that the control characters don't decide about, and calculates the levels out of it. For that, it splits the paragraph into isolating run sequences (rule
     * X10). Such a sequence has all characters of the same level that follow each other, even if an isolate is between them. The rules W1 to N2 get applied to each of them.<br><br>
     *
     * At the end, letters that go against the direction of their level get a higher one, and so do numbers (rules I1 and I2).
     *
     * @param brackets If rule N0 gets applied.
     */
    private void resolveSequences(boolean brackets) {
        Arrays.fill(this.visited, 0, this.length, false);
        byte previousLevel = this.paragraphLevel;
        for (int i = 0; i < this.length; i++) {
            if (isRemoved(this.originalTypes[i])) {
                continue;
            }
            byte level = this.levels[i];
            if (!this.visited[i]) {
                int following = this.collectSequence(i);
                byte followingLevel = (following < this.length) ? this.levels[following] : this.paragraphLevel;
                byte first = getDirection(Math.max(previousLevel, level));
                byte last = getDirection(Math.max(followingLevel, level));
                this.resolveWeakTypes(first);
                if (brackets) {
                    this.resolveBrackets(first, getDirection(level));
                }
                this.resolveNeutralTypes(first, last, getDirection(level));
            }
            previousLevel = level;
        }
        // I1 and I2. The levels before that decide about the sequences, so this can't happen earlier
        for (int i = 0; i < this.length; i++) {
            byte level = this.levels[i];
            byte type = this.types[i];
            if (isRemoved(this.originalTypes[i])) {
                // Rule X9 leaves the level of these open. They stay in the run before them
                this.levels[i] = (i > 0) ? this.levels[i - 1] : this.paragraphLevel;
            } else if ((level & 1) == 0) {
                this.levels[i] = (byte) ((type == R) ? level + 1 : (type == AN || type == EN) ? level + 2 : level);
            } else {
                this.levels[i] = (byte) ((type == L || type == AN || type == EN) ? level + 1 : level);
            }
        }
    }

    private static byte getDirection(int level) {
        return ((level & 1) == 0) ? L : R;
    }

    /**
     * Collects the isolating run sequence that starts at a character in {@link #sequence} (definition BD13).
     *
     * @return The next character behind the sequence, or the length of the paragraph if there is none, or if the sequence ends with an open isolate.
     */
    private int collectSequence(int first) {
        this.sequenceLength = 0;
        byte level = this.levels[first];
        int current = first;
        while (true) {
            this.sequence[this.sequenceLength++] = current;
            this.visited[current] = true;
            int next = current + 1;
            while (next < this.length && isRemoved(this.originalTypes[next])) {
                next++;
            }
            if (next < this.length && this.levels[next] == level && !this.visited[next]) {
                current = next;
            } else if (isIsolate(this.originalTypes[current])) {
                int pdi = this.matchingPdis[current];
                if (pdi < 0 || this.levels[pdi] != level || this.visited[pdi]) {
                    return this.length;
                }
                current = pdi;
            } else {
                return next;
            }
        }
    }

    /**
     * Decides about marks and numbers in the sequence (rules W1 to W7). Marks take over the type of the character before them. Separators between digits and signs like % and $ next to them become a
     * part of the number, all others become neutral like punctuation.
     *
     * @param first The direction that counts in front of the sequence.
     */
    private void resolveWeakTypes(byte first) {
        byte previous = first;
        byte strong = first;
        for (int i = 0; i < this.sequenceLength; i++) {
            int index = this.sequence[i];
            byte type = this.types[index];
            // W1
            if (type == NSM) {
                type = (isIsolate(previous) || previous == PDI) ? ON : previous;
            }
            previous = type;
            // W2 and W3
            if (type == L || type == R || type == AL) {
                strong = type;
            } else if (type == EN && strong == AL) {
                type = AN;
            }
            this.types[index] = (type == AL) ? R : type;
        }
        // W4
        for (int i = 1; i < this.sequenceLength - 1; i++) {
            byte type = this.types[this.sequence[i]];
            if (type == ES || type == CS) {
                byte before = this.types[this.sequence[i - 1]];
                if (before == this.types[this.sequence[i + 1]] && (before == EN || before == AN && type == CS)) {
                    this.types[this.sequence[i]] = before;
                }
            }
        }
        strong = first;
        for (int i = 0; i < this.sequenceLength; i++) {
            int index = this.sequence[i];
            byte type = this.types[index];
            if (type == ET) {
                // W5 and W6
                int end = i + 1;
                while (end < this.sequenceLength && this.types[this.sequence[end]] == ET) {
                    end++;
                }
                boolean number = i > 0 && this.types[this.sequence[i - 1]] == EN || end < this.sequenceLength && this.types[this.sequence[end]] == EN;
                for (int j = i; j < end; j++) {
                    this.types[this.sequence[j]] = number ? EN : ON;
                }
                type = this.types[index];
            } else if (type == ES || type == CS) {
                this.types[index] = ON;
            } else if (type == L || type == R) {
                strong = type;
            }
            // W7 changes the type to L, but W5 has to see that it was a number, so this happens in another pass
            if (type == EN && strong == L) {
                this.closingBrackets[i] = 1;
            } else {
                this.closingBrackets[i] = 0;
            }
        }
        for (int i = 0; i < this.sequenceLength; i++) {
            if (this.closingBrackets[i] != 0) {
                this.types[this.sequence[i]] = L;
            }
        }
    }

    /**
     * Gives both brackets of a pair the same direction (rule N0). It's the one of the level if anything inside of the brackets has it, otherwise the one of the text in front of them. Pairs without
     * any letters or numbers inside stay neutral.
     *
     * @param first The direction that counts in front of the sequence.
     * @param embedding The direction of the level of the sequence.
     */
    private void resolveBrackets(byte first, byte embedding) {
        Arrays.fill(this.closingBrackets, 0, this.sequenceLength, 0);
        int open = 0;
        for (int i = 0; i < this.sequenceLength; i++) {
            int index = this.sequence[i];
            if (this.types[index] != ON) {
                continue;
            }
            int codepoint = getCanonicalBracket(this.codepoints[this.start + index]);
            int category = Character.getType(codepoint);
            if (category == Character.START_PUNCTUATION && isBracket(codepoint)) {
                if (open == MAX_OPEN_BRACKETS) {
                    break;
                }
                this.openBrackets[open++] = i;
            } else if (category == Character.END_PUNCTUATION && isBracket(codepoint)) {
                int opening = CharacterData.getMirrored(codepoint);
                for (int j = open - 1; j >= 0; j--) {
                    if (getCanonicalBracket(this.codepoints[this.start + this.sequence[this.openBrackets[j]]]) == opening) {
                        this.closingBrackets[this.openBrackets[j]] = i;
                        open = j;
                        break;
                    }
                }
            }
        }
        for (int i = 0; i < this.sequenceLength; i++) {
            int closing = this.closingBrackets[i];
            if (closing > 0) {
                byte direction = this.findBracketDirection(i, closing, first, embedding);
                if (direction != ON) {
                    this.setBracketDirection(i, direction);
                    this.setBracketDirection(closing, direction);
                }
            }
        }
    }

    /**
     * Finds the direction for one pair of brackets, see {@link #resolveBrackets(byte, byte)}.
     *
     * @return ON if nothing inside of them has a direction.
     */
    private byte findBracketDirection(int opening, int closing, byte first, byte embedding) {
        boolean opposite = false;
        for (int i = opening + 1; i < closing; i++) {
            byte type = getStrongType(this.types[this.sequence[i]]);
            if (type == embedding) {
                return embedding;
            }
            opposite |= type != ON;
        }
        if (!opposite) {
            return ON;
        }
        for (int i = opening - 1; i >= 0; i--) {
            byte type = getStrongType(this.types[this.sequence[i]]);
            if (type != ON) {
                return (type == embedding) ? embedding : type;
            }
        }
        return first;
    }

    /**
     * Also changes the marks behind the bracket, which were part of it before rule W1.
     */
    private void setBracketDirection(int position, byte direction) {
        this.types[this.sequence[position]] = direction;
        for (int i = position + 1; i < this.sequenceLength && this.originalTypes[this.sequence[i]] == NSM; i++) {
            this.types[this.sequence[i]] = direction;
        }
    }

    private static boolean isBracket(int codepoint) {
        return Character.isMirrored(codepoint) && CharacterData.getMirrored(codepoint) != codepoint;
    }

    /**
     * There are two characters for the same angle brackets.
     */
    private static int getCanonicalBracket(int codepoint) {
        return (codepoint == 0x2329) ? 0x3008 : (codepoint == 0x232A) ? 0x3009 : codepoint;
    }

    /**
     * Numbers count as text from right to left for neutral characters. ON for everything without a direction.
     */
    private static byte getStrongType(byte type) {
        return (type == L) ? L : (type == R || type == EN || type == AN) ? R : ON;
    }

    /**
     * Gives spaces, punctuation and everything else without a direction the one of the text around it, if it's the same on both sides. Otherwise, they get the direction of the level (rules N1 and
     * N2).
     *
     * @param first The direction that counts in front of the sequence.
     * @param last The direction that counts behind the sequence.
     * @param embedding The direction of the level of the sequence.
     */
    private void resolveNeutralTypes(byte first, byte last, byte embedding) {
        byte before = first;
        for (int i = 0; i < this.sequenceLength; i++) {
            byte type = this.types[this.sequence[i]];
            if (!isNeutral(type)) {
                before = getStrongType(type);
                continue;
            }
            int end = i + 1;
            while (end < this.sequenceLength && isNeutral(this.types[this.sequence[end]])) {
                end++;
            }
            byte after = (end < this.sequenceLength) ? getStrongType(this.types[this.sequence[end]]) : last;
            byte direction = (before == after) ? before : embedding;
            for (int j = i; j < end; j++) {
                this.types[this.sequence[j]] = direction;
            }
            i = end - 1;
        }
    }

    /**
     * Gives tabs, the spaces before them and the spaces at the end the level of the paragraph, because they don't belong to the text around them (rule L1 for the whole paragraph).
     */
    private void resetSeparators() {
        boolean trailing = true;
        for (int i = this.length - 1; i >= 0; i--) {
            byte type = this.originalTypes[i];
            if (type == B || type == S) {
                trailing = true;
            } else if (type != WS && !isRemoved(type) && !isIsolate(type) && type != PDI) {
                trailing = false;
            }
            if (trailing) {
                this.levels[i] = this.paragraphLevel;
            }
        }
    }

}
