package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;

/**
 * Reads which speaker every channel of a PCM track belongs to. The ISO standard and QuickTime have different boxes for that. All other codecs have their own fixed order, so these boxes don't matter there.
 */
final class ChannelLayouts {

    /** Version and flags of a box. */
    private static final int BOX_FIELDS_SIZE = 4;

    // stream_structure of the "chnl" box
    private static final int CHANNEL_STRUCTURED = 1;
    /** A speaker position with this value is followed by 3 bytes with angles. */
    private static final int EXPLICIT_POSITION = 126;

    // mChannelLayoutTag of the "chan" box. The upper 16 bits are the number of the layout, the lower ones are the number of channels
    private static final int DESCRIPTIONS_LAYOUT = 0;
    private static final int BITMAP_LAYOUT = 1;
    private static final int FIRST_MPEG_LAYOUT = 113;
    private static final int FIRST_WAVE_LAYOUT = 185;
    private static final int DESCRIPTION_SIZE = 20;

    /** The layouts for MPEG, DVDs and Audio Units from number 113 on. The numbers are labels, see {@link #ofLabel(int)}. */
    private static final byte[][] MPEG_LAYOUTS = {
            {1, 2, 3}, {3, 1, 2}, {1, 2, 3, 9}, {3, 1, 2, 9}, {1, 2, 3, 5, 6}, {1, 2, 5, 6, 3}, {1, 3, 2, 5, 6}, {3, 1, 2, 5, 6}, {1, 2, 3, 4, 5, 6}, {1, 2, 5, 6, 3, 4}, {1, 3, 2, 5, 6, 4},
            {3, 1, 2, 5, 6, 4}, {1, 2, 3, 4, 5, 6, 9}, {1, 2, 3, 4, 5, 6, 7, 8}, {3, 7, 8, 1, 2, 5, 6, 4}, {1, 2, 3, 4, 5, 6, 33, 34}, {1, 2, 5, 6, 3, 4, 7, 8}, {1, 2, 3, 4, 5, 6, 38, 39}, {1, 2, 9},
            {1, 2, 5, 6}, {1, 2, 4}, {1, 2, 4, 9}, {1, 2, 4, 5, 6}, {1, 2, 3, 4}, {1, 2, 3, 4, 9}, {1, 2, 5, 6, 4}, {1, 2, 5, 6, 3, 9}, {1, 2, 5, 6, 3, 33, 34}
    };
    /** The layouts for WAVE files from number 185 on. */
    private static final byte[][] WAVE_LAYOUTS = {{1, 2, 33, 34}, {1, 2, 3, 33, 34}, {1, 2, 3, 4, 33, 34}, {1, 2, 3, 4, 9, 5, 6}, {1, 2, 3, 4, 33, 34, 5, 6}};
    /** The first layouts of the ISO standard (ChannelConfiguration, ISO/IEC 23091-3), as speaker positions, see {@link #ofPosition(int)}. The missing ones have more channels or don't tell the speakers. */
    private static final byte[][] ISO_LAYOUTS = {{}, {2}, {0, 1}, {0, 1, 2}, {0, 1, 2, 10}, {0, 1, 2, 4, 5}, {0, 1, 2, 3, 4, 5}, {0, 1, 2, 3, 4, 5, 6, 7}, {}, {0, 1, 10}, {0, 1, 4, 5}, {0, 1, 2, 3, 4, 5, 10}, {0, 1, 2, 3, 4, 5, 8, 9}};

    private ChannelLayouts() {
    }

    /**
     * Reads a "chnl" box (ISO/IEC 14496-12, section 12.2.4).
     *
     * @param box The content of the box.
     * @param channels Number of channels in the sample entry.
     * @return One speaker for every channel. If the box doesn't tell them, it's the default order.
     */
    @NotNull
    static Speaker @NotNull [] readIso(byte @NotNull [] box, int channels) {
        if (box.length <= BOX_FIELDS_SIZE) return Speaker.getDefaults(channels);
        boolean newVersion = box[0] != 0;
        int structure = newVersion ? (box[BOX_FIELDS_SIZE] >> 4) & 0x0F : box[BOX_FIELDS_SIZE];
        // Version 1 has the number of channels here. The one in the sample entry is the same
        int position = BOX_FIELDS_SIZE + (newVersion ? 2 : 1);
        if ((structure & CHANNEL_STRUCTURED) == 0 || position >= box.length) return Speaker.getDefaults(channels);
        int layout = box[position++] & 0xFF;
        if (layout != 0) return (layout < ISO_LAYOUTS.length && ISO_LAYOUTS[layout].length == channels) ? ofPositions(ISO_LAYOUTS[layout]) : Speaker.getDefaults(channels);
        if (newVersion) position++;
        Speaker[] speakers = new Speaker[channels];
        for (int i = 0; i < channels; i++) {
            if (position >= box.length) return Speaker.getDefaults(channels);
            int speaker = box[position++];
            speakers[i] = ofPosition(speaker);
            if (speaker == EXPLICIT_POSITION) position += 3;
        }
        return speakers;
    }

    private static Speaker[] ofPositions(byte[] positions) {
        Speaker[] speakers = new Speaker[positions.length];
        for (int i = 0; i < speakers.length; i++) speakers[i] = ofPosition(positions[i]);
        return speakers;
    }

    /**
     * Converts a speaker position of the ISO standard (OutputChannelPosition, ISO/IEC 23091-3).
     */
    private static Speaker ofPosition(int position) {
        return switch (position) {
            case 0 -> Speaker.FRONT_LEFT;
            case 1 -> Speaker.FRONT_RIGHT;
            case 2 -> Speaker.FRONT_CENTER;
            case 3, 26 -> Speaker.LOW_FREQUENCY;
            // The surround speakers of 5.1 sound, others that are exactly at the side, and the ones between both
            case 4, 11, 13 -> Speaker.SIDE_LEFT;
            case 5, 12, 14 -> Speaker.SIDE_RIGHT;
            // The wide speakers are between the front and the side
            case 6, 15 -> Speaker.FRONT_LEFT_OF_CENTER;
            case 7, 16 -> Speaker.FRONT_RIGHT_OF_CENTER;
            case 8 -> Speaker.BACK_LEFT;
            case 9 -> Speaker.BACK_RIGHT;
            case 10 -> Speaker.BACK_CENTER;
            case 17 -> Speaker.TOP_FRONT_LEFT;
            case 18 -> Speaker.TOP_FRONT_RIGHT;
            case 19 -> Speaker.TOP_FRONT_CENTER;
            case 20, 23 -> Speaker.TOP_BACK_LEFT;
            case 21, 24 -> Speaker.TOP_BACK_RIGHT;
            case 22 -> Speaker.TOP_BACK_CENTER;
            case 25 -> Speaker.TOP_CENTER;
            default -> Speaker.UNKNOWN;
        };
    }

    /**
     * Reads a "chan" box. It contains the structure AudioChannelLayout of Core Audio, with the highest byte first: the number of a known layout, a channel mask, and a list with a label for every channel.
     * Only one of these counts.
     *
     * @param box The content of the box.
     * @param channels Number of channels in the sample entry.
     * @return One speaker for every channel. If the box doesn't tell them, it's the default order.
     */
    @NotNull
    static Speaker @NotNull [] readQuickTime(byte @NotNull [] box, int channels) {
        if (box.length < BOX_FIELDS_SIZE + 12) return Speaker.getDefaults(channels);
        int layout = BoxReader.getShort(box, BOX_FIELDS_SIZE);
        if (layout == BITMAP_LAYOUT) return Speaker.fromMask(channels, BoxReader.getInt(box, BOX_FIELDS_SIZE + 4));
        if (layout == DESCRIPTIONS_LAYOUT) {
            int start = BOX_FIELDS_SIZE + 12;
            if (BoxReader.getInt(box, BOX_FIELDS_SIZE + 8) != channels || box.length - start < channels * DESCRIPTION_SIZE) return Speaker.getDefaults(channels);
            Speaker[] speakers = new Speaker[channels];
            for (int i = 0; i < channels; i++) speakers[i] = ofLabel(BoxReader.getInt(box, start + i * DESCRIPTION_SIZE));
            return speakers;
        }
        byte[][] layouts = (layout >= FIRST_WAVE_LAYOUT) ? WAVE_LAYOUTS : MPEG_LAYOUTS;
        int index = layout - ((layout >= FIRST_WAVE_LAYOUT) ? FIRST_WAVE_LAYOUT : FIRST_MPEG_LAYOUT);
        if (index < 0 || index >= layouts.length || layouts[index].length != channels) return Speaker.getDefaults(channels);
        Speaker[] speakers = new Speaker[channels];
        for (int i = 0; i < channels; i++) speakers[i] = ofLabel(layouts[index][i]);
        return speakers;
    }

    /**
     * Converts a channel label of Core Audio (AudioChannelLabel).
     */
    private static Speaker ofLabel(int label) {
        return switch (label) {
            case 1 -> Speaker.FRONT_LEFT;
            case 2 -> Speaker.FRONT_RIGHT;
            // The second one is mono
            case 3, 42 -> Speaker.FRONT_CENTER;
            case 4, 37 -> Speaker.LOW_FREQUENCY;
            case 5, 10, 55 -> Speaker.SIDE_LEFT;
            case 6, 11, 56 -> Speaker.SIDE_RIGHT;
            // The second ones are wide speakers
            case 7, 35 -> Speaker.FRONT_LEFT_OF_CENTER;
            case 8, 36 -> Speaker.FRONT_RIGHT_OF_CENTER;
            case 9, 44 -> Speaker.BACK_CENTER;
            case 12 -> Speaker.TOP_CENTER;
            case 13 -> Speaker.TOP_FRONT_LEFT;
            case 14 -> Speaker.TOP_FRONT_CENTER;
            case 15 -> Speaker.TOP_FRONT_RIGHT;
            case 16, 52 -> Speaker.TOP_BACK_LEFT;
            case 17, 53 -> Speaker.TOP_BACK_CENTER;
            case 18, 54 -> Speaker.TOP_BACK_RIGHT;
            case 33, 63 -> Speaker.BACK_LEFT;
            case 34, 64 -> Speaker.BACK_RIGHT;
            default -> Speaker.UNKNOWN;
        };
    }

}
