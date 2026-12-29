package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The content of a composition segment: which images are on the screen from now on, and where. It always describes the complete screen, so nothing of the composition before it stays.<br><br>
 *
 * The flag for display sets that only change the colors isn't needed, because such a segment lists the images again.
 *
 * @param width Size of the frame that all positions belong to, normally the size of the video on the disc.
 * @param elements From the back to the front.
 */
record Composition(int width, int height, int palette, @NotNull List<Element> elements) {

    /**
     * Only has what changed, so the display sets before it are needed too.<br>
     * This and the next three are the possible values of the upper two bits of the state. Their order is important, because {@link Timeline#findState} looks for a state that is at least as high as the
     * wanted one.
     */
    static final int NORMAL = 0;
    /** Contains everything that is needed to start decoding here, in the middle of an epoch. */
    static final int ACQUISITION_POINT = 1;
    /** Nothing from before is needed or can get used anymore. */
    static final int EPOCH_START = 2;
    /** The first display set in another part of the disc, where the epoch of the part before goes on. Contains everything too, because players can also start there. */
    private static final int EPOCH_CONTINUE = 3;

    private static final int NUMBER_OFFSET = 5;
    private static final int STATE_OFFSET = 7;
    private static final int PALETTE_OFFSET = 9;
    private static final int COUNT_OFFSET = 10;
    private static final int HEAD_SIZE = 11;
    /** Discs can only have 2. */
    private static final int MAX_ELEMENTS = 16;
    private static final int ELEMENT_SIZE = 8;
    private static final int CROP_SIZE = 8;
    private static final int CROPPED_FLAG = 0x80;
    private static final int FORCED_FLAG = 0x40;

    /**
     * @return NULL if the segment is too short. Elements that are missing at the end get left out.
     */
    @Nullable
    static Composition read(@NotNull SegmentReader segment) {
        if (segment.size() < HEAD_SIZE) return null;
        int count = Math.min(segment.readByte(COUNT_OFFSET), MAX_ELEMENTS);
        List<Element> elements = new ArrayList<>(count);
        int offset = HEAD_SIZE;
        for (int i = 0; i < count && offset + ELEMENT_SIZE <= segment.size(); i++) {
            int flags = segment.readByte(offset + 3);
            boolean cropped = (flags & CROPPED_FLAG) != 0;
            int size = ELEMENT_SIZE + (cropped ? CROP_SIZE : 0);
            if (offset + size > segment.size()) break;
            Crop crop = cropped ? new Crop(segment.readShort(offset + 8), segment.readShort(offset + 10), segment.readShort(offset + 12), segment.readShort(offset + 14)) : null;
            elements.add(new Element(segment.readShort(offset), (flags & FORCED_FLAG) != 0, segment.readShort(offset + 4), segment.readShort(offset + 6), crop));
            offset += size;
        }
        return new Composition(segment.readShort(0), segment.readShort(2), segment.readByte(PALETTE_OFFSET), elements);
    }

    /**
     * Reads if the display set of a composition needs the ones before it. The first one of a continued epoch counts as {@link #ACQUISITION_POINT}, because both contain everything. Also works if the end
     * of the segment is missing. If the state is missing too, it's a normal one.
     *
     * @return {@link #NORMAL}, {@link #ACQUISITION_POINT} or {@link #EPOCH_START}.
     */
    static int readState(@NotNull SegmentReader segment) {
        int state = (segment.size() > STATE_OFFSET) ? segment.readByte(STATE_OFFSET) >> 6 : NORMAL;
        return (state == EPOCH_CONTINUE) ? ACQUISITION_POINT : state;
    }

    /**
     * Counts up with every composition of the track. Returns -1 if it's missing.
     */
    static int readNumber(@NotNull SegmentReader segment) {
        return (segment.size() >= NUMBER_OFFSET + 2) ? segment.readShort(NUMBER_OFFSET) : -1;
    }

    /**
     * If all images start inside of a frame with this size.
     */
    boolean fitsInto(int width, int height) {
        for (Element element : this.elements) {
            if (element.x >= width || element.y >= height) return false;
        }
        return true;
    }

    /**
     * One image on the screen. The window that it belongs to isn't needed. It only tells players which part of the screen they have to draw again.
     *
     * @param forced If the image also has to get shown when the subtitles are off.
     * @param x Position in the frame.
     * @param crop The visible part of the image, or null for all of it. Its upper left corner is at the position.
     */
    record Element(int object, boolean forced, int x, int y, @Nullable Crop crop) {
    }

    record Crop(int x, int y, int width, int height) {
    }

}
