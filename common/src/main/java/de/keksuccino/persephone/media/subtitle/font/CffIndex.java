package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * An INDEX of the CFF format: a list of elements with different sizes, like all glyphs or all subroutines.
 */
final class CffIndex {

    static final CffIndex EMPTY = new CffIndex(new LazyTable(FontSource.of("", new byte[0]), 0L, 0), FontTable.EMPTY, 0, 1, 0);

    /** Neither glyphs nor subroutines can have larger numbers, although the count has 4 bytes in CFF2. */
    private static final int MAX_COUNT = 1 << 16;

    private final LazyTable table;
    private final FontTable offsets;
    private final int count;
    private final int offsetSize;
    /** The offsets of the elements count from here. The first one is 1. */
    private final int dataStart;

    private CffIndex(@NotNull LazyTable table, @NotNull FontTable offsets, int count, int offsetSize, int dataStart) {
        this.table = table;
        this.offsets = offsets;
        this.count = count;
        this.offsetSize = offsetSize;
        this.dataStart = dataStart;
    }

    /**
     * @param longCount If the count has 4 bytes instead of 2, which is the only difference in CFF2.
     */
    @NotNull
    static CffIndex read(@NotNull LazyTable table, int start, boolean longCount) throws IOException {
        int countSize = longCount ? 4 : 2;
        FontTable header = table.read(start, countSize + 1);
        int count = longCount ? header.i32(0) : header.u16(0);
        int offsetSize = header.u8(countSize);
        int offsetStart = start + countSize + 1;
        if (count <= 0 || count > MAX_COUNT || count >= table.length() || offsetSize < 1 || offsetSize > 4) return new CffIndex(table, FontTable.EMPTY, 0, 1, start + countSize - 1);
        int offsetLength = (int) Math.min((count + 1L) * offsetSize, table.length());
        return new CffIndex(table, table.read(offsetStart, offsetLength), count, offsetSize, offsetStart + offsetLength - 1);
    }

    int count() {
        return this.count;
    }

    private int getOffset(int index) {
        int position = index * this.offsetSize;
        return switch (this.offsetSize) {
            case 1 -> this.offsets.u8(position);
            case 2 -> this.offsets.u16(position);
            case 3 -> this.offsets.u24(position);
            default -> this.offsets.i32(position);
        };
    }

    /**
     * Where the INDEX ends in the table, because other parts of the format follow directly.
     */
    int getEnd() {
        return this.dataStart + Math.max(1, this.getOffset(this.count));
    }

    /**
     * @return Empty if there is no such element.
     */
    @NotNull
    FontTable get(int index) throws IOException {
        if (index < 0 || index >= this.count) return FontTable.EMPTY;
        int start = this.getOffset(index);
        return this.table.read(this.dataStart + start, this.getOffset(index + 1) - start);
    }

}
