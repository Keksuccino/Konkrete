package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * One of the 32 configurations that the first byte of a packet can choose (RFC 6716, section 3.1). All frames of a packet have the same one.
 *
 * @param samples Length of a frame in samples per channel.
 * @param silkSampleRate Internal sample rate of the SILK part: 8000, 12000 or 16000. It's 0 if the mode is CELT.
 * @param endBand The CELT part only has the bands of the spectrum below this one: 13 of them for frequencies up to 4 kHz, 17 up to 8 kHz, 19 up to 12 kHz, or 21 up to 20 kHz. If the mode is SILK,
 *                this is for the redundant CELT frames (section 4.5.1.4). CELT has no setting for the 12000 Hz of SILK, so its redundant frames use 17 bands, like the ones for 16000 Hz.
 */
record Configuration(@NotNull Mode mode, int samples, int silkSampleRate, int endBand) {

    private static final Configuration[] ALL = createAll();

    /**
     * @param toc The first byte of a packet.
     */
    @NotNull
    static Configuration of(int toc) {
        return ALL[(toc & 0xFF) >> 3];
    }

    private static Configuration @NotNull [] createAll() {
        Configuration[] all = new Configuration[32];
        for (int number = 0; number < all.length; number++) {
            int samples = OpusPackets.getFrameSamples(number << 3);
            if (number < 12) {
                all[number] = new Configuration(Mode.SILK, samples, 8000 + ((number >> 2) * 4000), (number < 4) ? 13 : 17);
            } else if (number < 16) {
                all[number] = new Configuration(Mode.HYBRID, samples, 16000, (number < 14) ? 19 : 21);
            } else {
                all[number] = new Configuration(Mode.CELT, samples, 0, (number < 20) ? 13 : (17 + (((number - 20) >> 2) * 2)));
            }
        }
        return all;
    }

    enum Mode {

        SILK,
        /** SILK for the frequencies up to 8 kHz and CELT for the ones above. */
        HYBRID,
        CELT

    }

}
