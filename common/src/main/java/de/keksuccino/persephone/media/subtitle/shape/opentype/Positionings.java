package de.keksuccino.persephone.media.subtitle.shape.opentype;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;

/**
 * The lookup types of <code>GPOS</code>. Every method returns if the subtable fits to the next glyph of the buffer, and moves the buffer behind the glyphs it's done with.<br><br>
 *
 * The device tables, which correct positions for tiny font sizes, get ignored.
 */
final class Positionings {

    /** Bits of a value format. Every one stands for a 16-bit number in the value record. The other bits are for device tables. */
    private static final int X_PLACEMENT = 0x01;
    private static final int Y_PLACEMENT = 0x02;
    private static final int X_ADVANCE = 0x04;

    private final GlyphBuffer buffer;
    private final GlyphMatcher matcher;
    private final Contexts contexts;
    private FontTable table;
    private OpenTypeFont font;
    private boolean rightToLeft;

    Positionings(GlyphBuffer buffer, GlyphMatcher matcher, Contexts contexts) {
        this.buffer = buffer;
        this.matcher = matcher;
        this.contexts = contexts;
    }

    /**
     * Prepares it for a new text.
     *
     * @param rightToLeft If the glyphs in the buffer go from right to left, see {@link LookupEngine#startRun}.
     */
    void startRun(OpenTypeFont font, boolean rightToLeft) {
        this.font = font;
        this.rightToLeft = rightToLeft;
    }

    void start(LayoutTable layout) {
        this.table = layout.table;
        this.contexts.setTable(layout.table);
    }

    boolean apply(int type, int subtable) {
        return switch (type) {
            case 1 -> this.applySingle(subtable);
            case 2 -> this.applyPair(subtable);
            case 3 -> this.applyCursive(subtable);
            case 4 -> this.applyMarkToBase(subtable);
            case 5 -> this.applyMarkToLigature(subtable);
            case 6 -> this.applyMarkToMark(subtable);
            case 7 -> this.contexts.apply(subtable);
            case 8 -> this.contexts.applyChained(subtable);
            default -> false;
        };
    }

    private int getCoverageIndex(int coverage, int glyph) {
        return GlyphSets.getCoverageIndex(this.table, coverage, glyph);
    }

    private int resolve(int base, int position) {
        return GlyphSets.resolve(this.table, base, position);
    }

    /**
     * Adds a value record to the position of a glyph. Vertical advances only count for vertical runs, which don't exist here.
     */
    private void addValue(int i, int format, int record) {
        int position = record;
        if ((format & X_PLACEMENT) != 0) {
            this.buffer.offsetsX[i] += this.font.scale(this.table.s16(position));
            position += 2;
        }
        if ((format & Y_PLACEMENT) != 0) {
            this.buffer.offsetsY[i] += this.font.scale(this.table.s16(position));
            position += 2;
        }
        if ((format & X_ADVANCE) != 0) {
            this.buffer.advances[i] += this.font.scale(this.table.s16(position));
        }
    }

    private static int getValueSize(int format) {
        return Integer.bitCount(format) * 2;
    }

    /**
     * Type 1: moves a single glyph.
     */
    private boolean applySingle(int subtable) {
        int index = this.getCoverageIndex(this.resolve(subtable, subtable + 2), this.buffer.glyphs[this.buffer.index]);
        if (index < 0) {
            return false;
        }
        int format = this.table.u16(subtable + 4);
        switch (this.table.u16(subtable)) {
            case 1 -> this.addValue(this.buffer.index, format, subtable + 6);
            case 2 -> {
                if (index >= this.table.u16(subtable + 6)) {
                    return false;
                }
                this.addValue(this.buffer.index, format, subtable + 8 + index * getValueSize(format));
            }
            default -> {
                return false;
            }
        }
        this.buffer.next();
        return true;
    }

    /**
     * Type 2: changes the distance between two glyphs. Format 1 lists the pairs, format 2 has a matrix with classes of glyphs.
     */
    private boolean applyPair(int subtable) {
        FontTable table = this.table;
        int first = this.buffer.index;
        int index = this.getCoverageIndex(this.resolve(subtable, subtable + 2), this.buffer.glyphs[first]);
        if (index < 0) {
            return false;
        }
        int second = this.matcher.next(first, false, 0, GlyphMatcher.ANY, 0, 0);
        if (second < 0) {
            return false;
        }
        int format1 = table.u16(subtable + 4);
        int format2 = table.u16(subtable + 6);
        int size1 = getValueSize(format1);
        int size2 = getValueSize(format2);
        int record;
        switch (table.u16(subtable)) {
            case 1 -> {
                int set = (index < table.u16(subtable + 8)) ? this.resolve(subtable, subtable + 10 + index * 2) : 0;
                record = this.findPair(set, this.buffer.glyphs[second], 2 + size1 + size2);
            }
            case 2 -> {
                int class1 = GlyphSets.getClass(table, this.resolve(subtable, subtable + 8), this.buffer.glyphs[first]);
                int class2 = GlyphSets.getClass(table, this.resolve(subtable, subtable + 10), this.buffer.glyphs[second]);
                int count2 = table.u16(subtable + 14);
                record = (class1 < table.u16(subtable + 12) && class2 < count2) ? subtable + 16 + (class1 * count2 + class2) * (size1 + size2) : 0;
            }
            default -> record = 0;
        }
        if (record == 0) {
            return false;
        }
        this.addValue(first, format1, record);
        this.addValue(second, format2, record + size1);
        // A second glyph that got changed can't be the first one of the next pair
        this.buffer.skipTo((format2 != 0) ? second + 1 : second);
        return true;
    }

    /**
     * Searches for the second glyph in the sorted pairs of the first one.
     *
     * @return Where its values start, or 0.
     */
    private int findPair(int set, int glyph, int recordSize) {
        if (set == 0) {
            return 0;
        }
        int low = 0;
        int high = this.table.u16(set) - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int record = set + 2 + middle * recordSize;
            int candidate = this.table.u16(record);
            if (candidate == glyph) {
                return record + 2;
            }
            if (candidate < glyph) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return 0;
    }

    /**
     * The X coordinate of an anchor. All formats start with both coordinates. A missing anchor is at 0, because the offset 0 is the header of the table and would give nonsense.
     * Format 2 also names a point of the outline. It's only there for hinted glyphs, and some fonts have wrong ones, so the coordinates count.
     */
    private int getAnchorX(int anchor) {
        return (anchor == 0) ? 0 : this.table.s16(anchor + 2);
    }

    private int getAnchorY(int anchor) {
        return (anchor == 0) ? 0 : this.table.s16(anchor + 4);
    }

    /**
     * Type 3: connects the exit of a glyph with the entry of the next one, for scripts that look like handwriting.
     */
    private boolean applyCursive(int subtable) {
        GlyphBuffer buffer = this.buffer;
        int coverage = this.resolve(subtable, subtable + 2);
        int current = buffer.index;
        int index = this.getCoverageIndex(coverage, buffer.glyphs[current]);
        int count = this.table.u16(subtable + 4);
        if (index < 0 || index >= count || this.table.u16(subtable) != 1) {
            return false;
        }
        int entry = this.resolve(subtable, subtable + 6 + index * 4);
        if (entry == 0) {
            return false;
        }
        int previous = this.matcher.previous(current, false, 0, GlyphMatcher.ANY, 0, 0);
        if (previous < 0) {
            return false;
        }
        int previousIndex = this.getCoverageIndex(coverage, buffer.glyphs[previous]);
        int exit = (previousIndex < 0 || previousIndex >= count) ? 0 : this.resolve(subtable, subtable + 8 + previousIndex * 4);
        if (exit == 0) {
            return false;
        }
        int entryX = this.font.scale(this.getAnchorX(entry));
        int exitX = this.font.scale(this.getAnchorX(exit));
        if (this.rightToLeft) {
            int distance = exitX + buffer.offsetsX[previous];
            buffer.advances[previous] -= distance;
            buffer.offsetsX[previous] -= distance;
            buffer.advances[current] = entryX + buffer.offsetsX[current];
        } else {
            buffer.advances[previous] = exitX + buffer.offsetsX[previous];
            int distance = entryX + buffer.offsetsX[current];
            buffer.advances[current] -= distance;
            buffer.offsetsX[current] -= distance;
        }
        // One of both keeps its height, and the other one gets attached to it
        int child = previous;
        int parent = current;
        int offsetY = this.font.scale(this.getAnchorY(entry)) - this.font.scale(this.getAnchorY(exit));
        if ((this.matcher.getFlags() & Lookup.RIGHT_TO_LEFT) == 0) {
            child = current;
            parent = previous;
            offsetY = -offsetY;
        }
        this.detachCursive(child, parent);
        buffer.attachments[child] = Attachments.cursive(parent - child);
        buffer.offsetsY[child] = offsetY;
        buffer.hasAttachments = true;
        if (buffer.attachments[parent] == Attachments.cursive(child - parent)) {
            // Never attach two glyphs to each other
            buffer.attachments[parent] = 0;
            buffer.offsetsY[parent] = 0;
        }
        buffer.next();
        return true;
    }

    /**
     * If a glyph is already attached to another one, turns the direction of that whole chain around, so that the glyph is free for a new parent.
     *
     * @param newParent Where the chain stops in any case.
     */
    private void detachCursive(int glyph, int newParent) {
        GlyphBuffer buffer = this.buffer;
        int child = glyph;
        int attachment = buffer.attachments[child];
        int offsetY = buffer.offsetsY[child];
        if (attachment == 0 || !Attachments.isCursive(attachment)) {
            return;
        }
        buffer.attachments[child] = 0;
        while (attachment != 0 && Attachments.isCursive(attachment)) {
            int parent = child + Attachments.getDistance(attachment);
            if (parent == newParent) {
                return;
            }
            int nextAttachment = buffer.attachments[parent];
            int nextOffsetY = buffer.offsetsY[parent];
            buffer.attachments[parent] = Attachments.cursive(child - parent);
            buffer.offsetsY[parent] = -offsetY;
            child = parent;
            attachment = nextAttachment;
            offsetY = nextOffsetY;
        }
    }

    /**
     * Type 4: puts a mark on the letter in front of it.
     */
    private boolean applyMarkToBase(int subtable) {
        int markIndex = this.getMarkIndex(subtable);
        if (markIndex < 0) {
            return false;
        }
        int baseCoverage = this.resolve(subtable, subtable + 4);
        int base = this.buffer.index;
        int baseIndex;
        do {
            base = this.matcher.previousWithFlags(base, GlyphBuffer.MARK);
            if (base < 0) {
                return false;
            }
            baseIndex = this.getCoverageIndex(baseCoverage, this.buffer.glyphs[base]);
        } while (baseIndex < 0 && !this.isFirstOfMultiple(base));
        return baseIndex >= 0 && this.attachMark(subtable, markIndex, this.resolve(subtable, subtable + 10), baseIndex, base);
    }

    /**
     * When one glyph got replaced with several ones, marks belong to the first of them. But a mark between them starts a new group.
     */
    private boolean isFirstOfMultiple(int i) {
        GlyphBuffer buffer = this.buffer;
        if (!buffer.isMultiplied(i) || buffer.getLigatureComponent(i) == 0 || i == 0) {
            return true;
        }
        return buffer.isMark(i - 1) || !buffer.isMultiplied(i - 1) || buffer.getLigatureId(i) != buffer.getLigatureId(i - 1) || buffer.getLigatureComponent(i) != buffer.getLigatureComponent(i - 1) + 1;
    }

    /**
     * Type 5: puts a mark on the part of a ligature that it belongs to.
     */
    private boolean applyMarkToLigature(int subtable) {
        GlyphBuffer buffer = this.buffer;
        int markIndex = this.getMarkIndex(subtable);
        int base = (markIndex < 0) ? -1 : this.matcher.previousWithFlags(buffer.index, GlyphBuffer.MARK);
        if (base < 0) {
            return false;
        }
        int ligatureIndex = this.getCoverageIndex(this.resolve(subtable, subtable + 4), buffer.glyphs[base]);
        int ligatures = this.resolve(subtable, subtable + 10);
        int ligature = (ligatureIndex < 0 || ligatures == 0 || ligatureIndex >= this.table.u16(ligatures)) ? 0 : this.resolve(ligatures, ligatures + 2 + ligatureIndex * 2);
        int componentCount = (ligature == 0) ? 0 : this.table.u16(ligature);
        if (componentCount == 0) {
            return false;
        }
        int id = buffer.getLigatureId(base);
        int component = buffer.getLigatureComponent(buffer.index);
        // Marks that don't know their part go to the last one
        int part = (id != 0 && id == buffer.getLigatureId(buffer.index) && component > 0) ? Math.min(component, componentCount) - 1 : componentCount - 1;
        return this.attachMark(subtable, markIndex, ligature, part, base);
    }

    /**
     * Type 6: puts a mark on another mark.
     */
    private boolean applyMarkToMark(int subtable) {
        GlyphBuffer buffer = this.buffer;
        int markIndex = this.getMarkIndex(subtable);
        int base = (markIndex < 0) ? -1 : this.matcher.previousWithFlags(buffer.index, this.matcher.getFlags() & ~Lookup.IGNORED_CLASSES);
        if (base < 0 || !buffer.isMark(base)) {
            return false;
        }
        int id1 = buffer.getLigatureId(buffer.index);
        int id2 = buffer.getLigatureId(base);
        int component1 = buffer.getLigatureComponent(buffer.index);
        int component2 = buffer.getLigatureComponent(base);
        // Both have to belong to the same letter, or to the same part of a ligature. A ligature of marks fits to everything
        boolean related = (id1 == id2) ? id1 == 0 || component1 == component2 : id1 > 0 && component1 == 0 || id2 > 0 && component2 == 0;
        if (!related) {
            return false;
        }
        int baseIndex = this.getCoverageIndex(this.resolve(subtable, subtable + 4), buffer.glyphs[base]);
        return baseIndex >= 0 && this.attachMark(subtable, markIndex, this.resolve(subtable, subtable + 10), baseIndex, base);
    }

    private int getMarkIndex(int subtable) {
        return (this.table.u16(subtable) == 1) ? this.getCoverageIndex(this.resolve(subtable, subtable + 2), this.buffer.glyphs[this.buffer.index]) : -1;
    }

    /**
     * The types 4 to 6 have the same structure: an array with the class and the anchor of every mark, and a matrix with an anchor for every base and every class of marks.
     *
     * @param matrix Starts with the number of rows.
     */
    private boolean attachMark(int subtable, int markIndex, int matrix, int row, int base) {
        FontTable table = this.table;
        int marks = this.resolve(subtable, subtable + 8);
        int classCount = table.u16(subtable + 6);
        if (marks == 0 || matrix == 0 || markIndex >= table.u16(marks) || row >= table.u16(matrix)) {
            return false;
        }
        int markClass = table.u16(marks + 2 + markIndex * 4);
        if (markClass >= classCount) {
            return false;
        }
        int baseAnchor = this.resolve(matrix, matrix + 2 + (row * classCount + markClass) * 2);
        if (baseAnchor == 0) {
            // Another subtable can still have an anchor for this class
            return false;
        }
        int markAnchor = this.resolve(marks, marks + 4 + markIndex * 4);
        int current = this.buffer.index;
        this.buffer.offsetsX[current] = this.font.scale(this.getAnchorX(baseAnchor) - this.getAnchorX(markAnchor));
        this.buffer.offsetsY[current] = this.font.scale(this.getAnchorY(baseAnchor) - this.getAnchorY(markAnchor)) + Attachments.getHeight(this.buffer, base);
        this.buffer.attachments[current] = Attachments.mark(base - current);
        this.buffer.hasAttachments = true;
        this.buffer.next();
        return true;
    }

}
