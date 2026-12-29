package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * One of the 32 configurations that the first byte of a packet can choose (RFC 6716, section 3.1). All frames of a packet have the same one.
 *
 * @param samples Length of a frame in samples per channel.
 * @param silkSampleRate Internal sample rate of the SILK part. Useless if the mode is CELT.
 * @param endBand Behind the last band of the CELT part, or of redundant CELT frames if the mode is SILK. CELT has no medium band, so that one uses wideband (section 4.5.1.4).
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
