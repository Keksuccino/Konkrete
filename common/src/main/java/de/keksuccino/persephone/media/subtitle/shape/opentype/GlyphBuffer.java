package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import java.util.Arrays;

/**
 * The glyphs of a run while it gets shaped. Every array has one entry per glyph.<br><br>
 *
 * Steps that change the number of glyphs work like this: {@link #startOutput()}, then every glyph from {@link #index} on gets taken over, replaced or removed, and {@link #finishOutput()}. In between,
 * the glyphs that are already done are the ones from 0 to {@link #outputLength}, and the ones that are still to come are the ones from {@link #index} to {@link #length}. Both parts are in the same arrays.
 * The gap between them grows when glyphs get removed, and moves the rest away when more get added than it has space for.
 */
public final class GlyphBuffer {

    /** Classes of glyphs in {@link #properties}. The first three also are the flags of a lookup that ignores this class, see {@link Lookup#flags}. */
    public static final int BASE = 0x02;
    public static final int LIGATURE = 0x04;
    public static final int MARK = 0x08;
    /** What happened to a glyph. This one: a lookup replaced it. */
    public static final int SUBSTITUTED = 0x10;
    /** The glyph replaced several ones. */
    public static final int LIGATED = 0x20;
    /** The glyph is one of several ones that replaced a single glyph. */
    public static final int MULTIPLIED = 0x40;
    private static final int HISTORY = SUBSTITUTED | LIGATED | MULTIPLIED;
    /** The class of a mark glyph out of the <code>GDEF</code> table. */
    public static final int MARK_CLASS_MASK = 0xFF00;
    /** The bit between the number of a ligature and the component, see {@link #properties}. It's set for the ligature itself, and not set for the marks on it. */
    private static final int LIGATURE_BASE = 0x10;

    /** Flags in {@link #characters}. The lowest 5 bits are the general category. */
    private static final int CATEGORY_MASK = 0x1F;
    private static final int IGNORABLE = 0x20;
    /** Together with {@link #IGNORABLE}, for invisible characters that lookups still have to see, see {@link #isHidden(int)}. */
    private static final int HIDDEN = 0x40;
    private static final int CONTINUATION = 0x80;
    private static final int NON_JOINER = 0x10000;
    private static final int JOINER = 0x20000;

    /** Joining only depends on the next character that isn't a mark, and nobody writes more marks than that. */
    private static final int MAX_CONTEXT = 5;

    /** Only broken fonts turn a part of a text into more glyphs than that. */
    private static final int MAX_LENGTH = 16384;

    /** Stands for a glyph that a font of Apple removed. It stays until the end, because it still separates its neighbors. */
    public static final int DELETED_GLYPH = 0xFFFF;

    /** Number of glyphs. While there is an output, the end of the glyphs that are still to come. */
    public int length;
    /** The next glyph that gets processed. */
    public int index;
    /** Number of glyphs that are done. */
    public int outputLength;
    /** The characters. Only valid until the first substitution, which doesn't update them anymore. */
    public int[] codepoints = new int[64];
    public int[] glyphs = new int[64];
    /** The index of the character that the glyph belongs to. */
    public int[] clusters = new int[64];
    /** Which features are on for the glyph, see {@link FeatureMap}. */
    public int[] masks = new int[64];
    /**
     * What is known about the glyphs, apart from their characters:
     * <ul>
     *     <li>Bits 0 to 15: the class of the glyph and what happened to it, for example {@link #MARK} and {@link #SUBSTITUTED}.</li>
     *     <li>Bits 16 to 19: the number of components if the glyph is a ligature. If it's a mark on a ligature, the component that the mark belongs to, starting with 1. If the glyph is one of several
     *     ones that replaced a single glyph, its place in them, starting with 0.</li>
     *     <li>Bit 20: if the glyph is the ligature itself.</li>
     *     <li>Bits 21 to 23: the number of the ligature that the glyph is or belongs to, or 0 if there is none.</li>
     *     <li>Bits 24 to 31: the number of the syllable.</li>
     * </ul>
     */
    public int[] properties = new int[64];
    /** Bits 0 to 7: general category and flags. Bits 8 to 15: combining class, or something else for spaces. Bits 16 and 17: joiners. Bits 18 to 31 belong to the shapers of single scripts. */
    public int[] characters = new int[64];
    /** Positions. Only valid after {@link #clearPositions()}. */
    public int[] advances = new int[64];
    public int[] offsetsX = new int[64];
    public int[] offsetsY = new int[64];
    /** Which other glyph this one is attached to, as a value of {@link Attachments#mark(int)} or {@link Attachments#cursive(int)}. 0 if it isn't attached. */
    public int[] attachments = new int[64];
    /** The characters around the run, which only decide about joined letters. The ones in front of it start with the nearest one. */
    public final int[] textBefore = new int[MAX_CONTEXT];
    public int textBeforeLength;
    public final int[] textBehind = new int[MAX_CONTEXT];
    public int textBehindLength;
    /** If there ever was an invisible character, see {@link #isIgnorable(int)}. */
    public boolean hasIgnorables;
    /** If any glyph has an attachment. Has to be set together with {@link #attachments}, otherwise they don't have an effect. */
    public boolean hasAttachments;
    private int lastLigature;

    /**
     * Removes everything.
     *
     * @param expectedLength How many characters come.
     */
    public void reset(int expectedLength) {
        this.length = 0;
        this.index = 0;
        this.outputLength = 0;
        this.lastLigature = 0;
        this.hasIgnorables = false;
        this.hasAttachments = false;
        this.ensureCapacity(expectedLength);
    }

    /**
     * Sets the characters in front of the run and behind it.
     */
    public void setContext(int[] codepoints, int start, int end, int contextStart, int contextEnd) {
        this.textBeforeLength = Math.max(0, Math.min(MAX_CONTEXT, start - contextStart));
        for (int i = 0; i < this.textBeforeLength; i++) {
            this.textBefore[i] = codepoints[start - 1 - i];
        }
        this.textBehindLength = Math.max(0, Math.min(MAX_CONTEXT, contextEnd - end));
        System.arraycopy(codepoints, end, this.textBehind, 0, this.textBehindLength);
    }

    /**
     * Adds a character at the end.
     */
    public void add(int codepoint, int cluster) {
        this.ensureCapacity(this.length + 1);
        this.codepoints[this.length] = codepoint;
        this.glyphs[this.length] = 0;
        this.clusters[this.length] = cluster;
        this.masks[this.length] = 0;
        this.properties[this.length] = 0;
        this.setCharacter(this.length, codepoint);
        this.length++;
    }

    private void ensureCapacity(int capacity) {
        if (capacity > this.glyphs.length) {
            int size = Math.max(capacity, this.glyphs.length * 2);
            this.codepoints = Arrays.copyOf(this.codepoints, size);
            this.glyphs = Arrays.copyOf(this.glyphs, size);
            this.clusters = Arrays.copyOf(this.clusters, size);
            this.masks = Arrays.copyOf(this.masks, size);
            this.properties = Arrays.copyOf(this.properties, size);
            this.characters = Arrays.copyOf(this.characters, size);
        }
    }

    // ---- Properties of characters

    /**
     * Replaces the character of a glyph with everything that depends on it.
     */
    public void setCharacter(int i, int codepoint) {
        this.codepoints[i] = codepoint;
        int category = Character.getType(codepoint);
        int value = category;
        if (codepoint >= 0x80) {
            if (CharacterData.isDefaultIgnorable(codepoint)) {
                value |= IGNORABLE;
                this.hasIgnorables = true;
                if (codepoint == 0x200C) {
                    value |= NON_JOINER;
                } else if (codepoint == 0x200D) {
                    value |= JOINER;
                } else if (codepoint >= 0x180B && codepoint <= 0x180D || codepoint == 0x180F || codepoint >= 0xE0020 && codepoint <= 0xE007F || codepoint == 0x34F) {
                    // Mongolian variation selectors, tags of emojis and the grapheme joiner. Lookups of fonts have to see them
                    value |= HIDDEN;
                }
            }
            if (CharacterData.isMark(category)) {
                value |= CONTINUATION | CharacterData.getCombiningClass(codepoint) << 8;
            }
        }
        this.characters[i] = value;
    }

    /**
     * The general category with the numbers of {@link Character}.
     */
    public int getCategory(int i) {
        return this.characters[i] & CATEGORY_MASK;
    }

    public void setCategory(int i, int category) {
        this.characters[i] = this.characters[i] & ~CATEGORY_MASK | category;
    }

    /**
     * If the character is a mark. That's independent of the glyph, see {@link #isMark(int)}.
     */
    public boolean isMarkCharacter(int i) {
        return CharacterData.isMark(this.characters[i] & CATEGORY_MASK);
    }

    /**
     * 0 for everything that isn't a mark.
     */
    public int getCombiningClass(int i) {
        return this.isMarkCharacter(i) ? this.characters[i] >>> 8 & 0xFF : 0;
    }

    public void setCombiningClass(int i, int combiningClass) {
        this.characters[i] = this.characters[i] & ~0xFF00 | combiningClass << 8;
    }

    /**
     * A number that somebody stored for a space. It has the place of the combining class, which spaces don't have. 0 if there is none.
     */
    public int getSpaceData(int i) {
        return (this.getCategory(i) == Character.SPACE_SEPARATOR) ? this.characters[i] >>> 8 & 0xFF : 0;
    }

    public void setSpaceData(int i, int data) {
        this.setCombiningClass(i, data);
    }

    /**
     * If the character is part of the same visible character as the one before it.
     */
    public boolean isContinuation(int i) {
        return (this.characters[i] & CONTINUATION) != 0;
    }

    public void setContinuation(int i) {
        this.characters[i] |= CONTINUATION;
    }

    /**
     * If the character is invisible. Glyphs that the font put there instead of it are not.
     */
    public boolean isIgnorable(int i) {
        return (this.characters[i] & IGNORABLE) != 0 && (this.properties[i] & SUBSTITUTED) == 0;
    }

    /**
     * If the character is invisible, but substitutions still have to see it, for example the variation selectors of Mongolian. So a rule only matches there if it contains the character. Lookups look
     * through most other invisible characters, see {@link #isIgnorable(int)}.
     */
    public boolean isHidden(int i) {
        return (this.characters[i] & HIDDEN) != 0;
    }

    /**
     * Lets lookups skip a hidden character like all other invisible ones.
     */
    public void unhide(int i) {
        this.characters[i] &= ~HIDDEN;
    }

    public boolean isNonJoiner(int i) {
        return (this.characters[i] & NON_JOINER) != 0;
    }

    public boolean isJoiner(int i) {
        return (this.characters[i] & JOINER) != 0;
    }

    /**
     * A value of a shaper for a single script, with 14 bits.
     */
    public int getScriptData(int i) {
        return this.characters[i] >>> 18;
    }

    public void setScriptData(int i, int data) {
        this.characters[i] = this.characters[i] & 0x3FFFF | data << 18;
    }

    // ---- Properties of glyphs

    public boolean isBase(int i) {
        return (this.properties[i] & BASE) != 0;
    }

    public boolean isLigature(int i) {
        return (this.properties[i] & LIGATURE) != 0;
    }

    public boolean isMark(int i) {
        return (this.properties[i] & MARK) != 0;
    }

    public boolean isSubstituted(int i) {
        return (this.properties[i] & SUBSTITUTED) != 0;
    }

    public boolean isLigated(int i) {
        return (this.properties[i] & LIGATED) != 0;
    }

    public boolean isMultiplied(int i) {
        return (this.properties[i] & MULTIPLIED) != 0;
    }

    /**
     * Sets class and history. Keeps the ligature and the syllable.
     */
    void setGlyphProperties(int i, int value) {
        this.properties[i] = this.properties[i] & 0xFFFF0000 | value;
    }

    /**
     * Forgets what happened to a glyph, so that later steps see it like a new one.
     */
    public void clearHistory(int i) {
        this.properties[i] &= ~HISTORY;
    }

    /**
     * Forgets which glyphs lookups have replaced until now.
     */
    public void clearSubstituted() {
        for (int i = 0; i < this.length; i++) {
            this.properties[i] &= ~SUBSTITUTED;
        }
    }

    public int getSyllable(int i) {
        return this.properties[i] >>> 24;
    }

    public void setSyllable(int i, int syllable) {
        this.properties[i] = this.properties[i] & 0x00FFFFFF | syllable << 24;
    }

    /**
     * The number of the ligature that a glyph is or belongs to. Only marks behind it belong to it, everything else has 0.
     */
    public int getLigatureId(int i) {
        return this.properties[i] >>> 21 & 0x07;
    }

    private boolean isLigatureBase(int i) {
        return (this.properties[i] >>> 16 & LIGATURE_BASE) != 0;
    }

    /**
     * The part of the ligature that a mark belongs to, starting with 1. If the glyph is one of several ones that replaced a single glyph, it's its place in them, starting with 0. For ligatures and
     * all other glyphs, it's 0, too.
     */
    public int getLigatureComponent(int i) {
        return this.isLigatureBase(i) ? 0 : this.properties[i] >>> 16 & 0x0F;
    }

    /**
     * How many characters a ligature stands for, 1 for all other glyphs.
     */
    public int getComponentCount(int i) {
        return (this.isLigature(i) && this.isLigatureBase(i)) ? this.properties[i] >>> 16 & 0x0F : 1;
    }

    void setLigature(int i, int id, int componentCount) {
        this.setLigatureBits(i, id << 5 | LIGATURE_BASE | componentCount & 0x0F);
    }

    void setLigatureMark(int i, int id, int component) {
        this.setLigatureBits(i, id << 5 | component & 0x0F);
    }

    private void setLigatureBits(int i, int bits) {
        this.properties[i] = this.properties[i] & 0xFF00FFFF | bits << 16;
    }

    /**
     * A new number for a ligature. There are only 7, but it's enough that ligatures near to each other have different ones.
     */
    int nextLigatureId() {
        this.lastLigature = this.lastLigature % 7 + 1;
        return this.lastLigature;
    }

    // ---- Output

    /**
     * Starts a step that can change the number of glyphs, see {@link GlyphBuffer}. {@link #finishOutput()} has to follow.
     */
    public void startOutput() {
        this.index = 0;
        this.outputLength = 0;
    }

    /**
     * Takes over everything that's left.
     */
    public void finishOutput() {
        if (this.outputLength == this.index) {
            // Nothing moved
            this.outputLength = this.length;
        } else {
            while (this.index < this.length) {
                this.next();
            }
        }
        this.length = this.outputLength;
        this.index = 0;
    }

    /**
     * Takes over the next glyph as it is.
     */
    public void next() {
        if (this.outputLength != this.index) {
            this.copy(this.index, this.outputLength);
        }
        this.index++;
        this.outputLength++;
    }

    /**
     * Takes over the next glyphs as they are, up to an index.
     */
    void skipTo(int index) {
        if (this.outputLength == this.index) {
            this.index = index;
            this.outputLength = index;
        } else {
            while (this.index < index) {
                this.next();
            }
        }
    }

    /**
     * Adds a glyph to the output that has the same properties as the next one, which stays the next one.
     *
     * @return The place of the new glyph, or -1 if there are too many.
     */
    public int insert() {
        if (!this.makeGap(1)) {
            return -1;
        }
        this.copy(this.index, this.outputLength);
        return this.outputLength++;
    }

    /**
     * Adds a character with its glyph to the output. It has no properties, no matter what the font says about the glyph.
     *
     * @return The place of the new glyph, or -1 if there are too many.
     */
    public int insert(int codepoint, int glyph, int cluster, int mask) {
        if (!this.makeGap(1)) {
            return -1;
        }
        int i = this.outputLength++;
        this.setCharacter(i, codepoint);
        this.glyphs[i] = glyph;
        this.clusters[i] = cluster;
        this.masks[i] = mask;
        this.properties[i] = 0;
        return i;
    }

    private void copy(int from, int to) {
        this.codepoints[to] = this.codepoints[from];
        this.glyphs[to] = this.glyphs[from];
        this.clusters[to] = this.clusters[from];
        this.masks[to] = this.masks[from];
        this.properties[to] = this.properties[from];
        this.characters[to] = this.characters[from];
    }

    /**
     * Moves the glyphs that are still to come away until there is enough space for new ones in front of them.
     */
    private boolean makeGap(int size) {
        int missing = size - (this.index - this.outputLength);
        if (missing <= 0) {
            return true;
        }
        if (this.outputLength + this.length - this.index + size > MAX_LENGTH) {
            return false;
        }
        // More than necessary, because the next substitution probably needs some, too
        int shift = missing + 16;
        this.ensureCapacity(this.length + shift);
        this.move(this.index, this.index + shift, this.length - this.index);
        this.index += shift;
        this.length += shift;
        return true;
    }

    private void move(int from, int to, int count) {
        System.arraycopy(this.codepoints, from, this.codepoints, to, count);
        System.arraycopy(this.glyphs, from, this.glyphs, to, count);
        System.arraycopy(this.clusters, from, this.clusters, to, count);
        System.arraycopy(this.masks, from, this.masks, to, count);
        System.arraycopy(this.properties, from, this.properties, to, count);
        System.arraycopy(this.characters, from, this.characters, to, count);
    }

    /**
     * Goes forward or back, so that the output has the given length. Glyphs that were done already come again.
     */
    void moveTo(int outputLength) {
        if (outputLength >= this.outputLength) {
            this.skipTo(this.index + outputLength - this.outputLength);
            return;
        }
        int count = this.outputLength - outputLength;
        if (this.index != this.outputLength) {
            // The gap is in front of the index, so there is always enough space
            this.move(outputLength, this.index - count, count);
        }
        this.index -= count;
        this.outputLength = outputLength;
    }

    // ---- Clusters

    /**
     * Makes the glyphs of a range one cluster, because it's not possible anymore to tell which character belongs to which glyph. They get the lowest cluster of the range. Neighbors with the same
     * cluster as the first or the last glyph also get it.<br><br>
     *
     * Between {@link #startOutput()} and {@link #finishOutput()}, this only works for glyphs that are still to come, so from {@link #index} on. The ones that are done need
     * {@link #mergeOutputClusters(int, int)}.
     */
    public void mergeClusters(int start, int end) {
        if (end - start < 2) {
            return;
        }
        int cluster = this.clusters[start];
        for (int i = start + 1; i < end; i++) {
            cluster = Math.min(cluster, this.clusters[i]);
        }
        // Everything that already belongs to the clusters at both ends comes with them
        while (end < this.length && this.clusters[end - 1] == this.clusters[end]) {
            end++;
        }
        while (this.index < start && this.clusters[start - 1] == this.clusters[start]) {
            start--;
        }
        if (this.index == start && this.clusters[start] != cluster) {
            int old = this.clusters[start];
            for (int i = this.outputLength - 1; i >= 0 && this.clusters[i] == old; i--) {
                this.clusters[i] = cluster;
            }
        }
        Arrays.fill(this.clusters, start, end, cluster);
    }

    /**
     * Makes glyphs one cluster that are already done, so the range has to be in front of {@link #outputLength}. Everything else is like in {@link #mergeClusters(int, int)}.
     */
    public void mergeOutputClusters(int start, int end) {
        if (end - start < 2) {
            return;
        }
        int cluster = this.clusters[start];
        for (int i = start + 1; i < end; i++) {
            cluster = Math.min(cluster, this.clusters[i]);
        }
        while (start > 0 && this.clusters[start - 1] == this.clusters[start]) {
            start--;
        }
        while (end < this.outputLength && this.clusters[end - 1] == this.clusters[end]) {
            end++;
        }
        if (end == this.outputLength) {
            int old = this.clusters[end - 1];
            for (int i = this.index; i < this.length && this.clusters[i] == old; i++) {
                this.clusters[i] = cluster;
            }
        }
        Arrays.fill(this.clusters, start, end, cluster);
    }

    /**
     * Removes the next glyph. If it was the only one of its cluster, its neighbor takes the cluster over.
     */
    public void delete() {
        int cluster = this.clusters[this.index];
        boolean survives = this.index + 1 < this.length && this.clusters[this.index + 1] == cluster || this.outputLength > 0 && this.clusters[this.outputLength - 1] == cluster;
        if (!survives) {
            if (this.outputLength > 0) {
                int old = this.clusters[this.outputLength - 1];
                if (cluster < old) {
                    for (int i = this.outputLength - 1; i >= 0 && this.clusters[i] == old; i--) {
                        this.clusters[i] = cluster;
                    }
                }
            } else if (this.index + 1 < this.length) {
                this.mergeClusters(this.index, this.index + 2);
            }
        }
        this.index++;
    }

    // ---- Order

    /**
     * Moves one glyph to another place in front of it, and everything in between one place back. Only for the time before there are positions, because they don't move along.<br><br>
     *
     * Between {@link #startOutput()} and {@link #finishOutput()}, both places have to be in front of {@link #outputLength}, or both from {@link #index} on, because old glyphs can be between these two
     * parts.
     */
    public void rotate(int from, int to) {
        int codepoint = this.codepoints[from];
        int glyph = this.glyphs[from];
        int cluster = this.clusters[from];
        int mask = this.masks[from];
        int property = this.properties[from];
        int character = this.characters[from];
        this.move(to, to + 1, from - to);
        this.set(to, codepoint, glyph, cluster, mask, property, character);
    }

    /**
     * Moves one glyph to another place behind it, and everything in between one place forward. Only for the time before there are positions, because they don't move along.<br><br>
     *
     * Between {@link #startOutput()} and {@link #finishOutput()}, both places have to be in front of {@link #outputLength}, or both from {@link #index} on, because old glyphs can be between these two
     * parts.
     */
    public void rotateForward(int from, int to) {
        int codepoint = this.codepoints[from];
        int glyph = this.glyphs[from];
        int cluster = this.clusters[from];
        int mask = this.masks[from];
        int property = this.properties[from];
        int character = this.characters[from];
        this.move(from + 1, from, to - from);
        this.set(to, codepoint, glyph, cluster, mask, property, character);
    }

    private void set(int i, int codepoint, int glyph, int cluster, int mask, int property, int character) {
        this.codepoints[i] = codepoint;
        this.glyphs[i] = glyph;
        this.clusters[i] = cluster;
        this.masks[i] = mask;
        this.properties[i] = property;
        this.characters[i] = character;
    }

    /**
     * Sorts marks by their combining class. Marks with the same one keep their order. The glyphs that change places become one cluster.
     */
    public void sortByCombiningClass(int start, int end) {
        for (int i = start + 1; i < end; i++) {
            int combiningClass = this.getCombiningClass(i);
            int target = i;
            while (target > start && this.getCombiningClass(target - 1) > combiningClass) {
                target--;
            }
            if (target < i) {
                this.mergeClusters(target, i + 1);
                this.rotate(i, target);
            }
        }
    }

    /**
     * Turns the order of a range around. Only for the time before there are positions.
     */
    public void reverse(int start, int end) {
        for (int left = start, right = end - 1; left < right; left++, right--) {
            swap(this.codepoints, left, right);
            swap(this.glyphs, left, right);
            swap(this.clusters, left, right);
            swap(this.masks, left, right);
            swap(this.properties, left, right);
            swap(this.characters, left, right);
        }
    }

    private static void swap(int[] array, int a, int b) {
        int value = array[a];
        array[a] = array[b];
        array[b] = value;
    }

    // ---- Positions

    /**
     * Sets all positions to 0 and removes all attachments. Has to be called after the substitutions and before anything uses the positions, because their arrays don't grow before that.
     */
    public void clearPositions() {
        if (this.advances.length < this.length) {
            int size = this.glyphs.length;
            this.advances = new int[size];
            this.offsetsX = new int[size];
            this.offsetsY = new int[size];
            this.attachments = new int[size];
        } else {
            Arrays.fill(this.advances, 0, this.length, 0);
            Arrays.fill(this.offsetsX, 0, this.length, 0);
            Arrays.fill(this.offsetsY, 0, this.length, 0);
            Arrays.fill(this.attachments, 0, this.length, 0);
        }
        this.hasAttachments = false;
    }

    /**
     * Adds copies of a glyph behind it. That also works for glyphs that have positions already, but there are some rules:
     * <ul>
     *     <li>The copies only get the vertical offset. Their advances and horizontal offsets are undefined, so the caller has to set them.</li>
     *     <li>Attachments don't move along with their glyphs. So it's only possible before {@link #clearPositions()}, or after {@link Attachments#resolve(GlyphBuffer, boolean)}.</li>
     *     <li>It doesn't work between {@link #startOutput()} and {@link #finishOutput()}.</li>
     * </ul>
     *
     * @return The number of copies, which is lower or even 0 if there would be too many glyphs.
     */
    public int repeat(int i, int copies) {
        int count = Math.min(copies, MAX_LENGTH - this.length);
        if (count <= 0) {
            return 0;
        }
        this.ensureCapacity(this.length + count);
        if (this.advances.length < this.length + count) {
            int size = this.glyphs.length;
            this.advances = Arrays.copyOf(this.advances, size);
            this.offsetsX = Arrays.copyOf(this.offsetsX, size);
            this.offsetsY = Arrays.copyOf(this.offsetsY, size);
            this.attachments = Arrays.copyOf(this.attachments, size);
        }
        int moved = this.length - i;
        this.move(i, i + count, moved);
        System.arraycopy(this.advances, i, this.advances, i + count, moved);
        System.arraycopy(this.offsetsX, i, this.offsetsX, i + count, moved);
        System.arraycopy(this.offsetsY, i, this.offsetsY, i + count, moved);
        for (int j = i + 1; j < i + count; j++) {
            this.copy(i, j);
            this.offsetsY[j] = this.offsetsY[i];
        }
        this.length += count;
        return count;
    }

}
