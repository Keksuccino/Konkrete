package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import de.keksuccino.persephone.media.video.webm.WebmColorInfo;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Vp9DecoderTest extends VideoDecoderTest {

    private static final int FIRST_SEED = 400;
    /** For the seeds from {@link #FIRST_SEED}, see {@link #assertRandomVideos}. */
    private static final String RANDOM_VIDEOS = "" +
            "--------29db6be225804ee50b7c9c95----------------e24585c86a26f78a--------5d25a7c9--------245988b7de7c869f2f50ceeea4128e0fc5550cafe5a315948d6d558f4af72e0bbd91f918" +
            "--------de90b235--------85f836d07745a10587c54b2a--------868f75b0--------2e187e5a1e8312f7e24c2bfdc8665677775bc01694c9180fde25d87a94728f48------------------------" +
            "--------737d1df78b19acec3f2f538d69fef024----------------43eb3dc9--------1a95504e--------78b9e479--------da73e543cfd8f1076e07ac6e1f9efbbae8e450d77acccf3f--------" +
            "b926cc54a7cd9ac77caaad4e228ab98caa94ab53f3c3cd7c9d13e6b7----------------a3c809bf00b22c337dc661d7--------f21209a4------------------------------------------------" +
            "64292cba7ead0a5b--------00343aa82942d887ec0d13a4b57997d1ad179b59--------35fb395b----------------66f5da20--------5670320d--------30bee67d--------37bb9cbcb006ac8e" +
            "--------c7ae197c9026e1153a961fad492fffdf--------06129397c50f9a13--------5bacb205df33fb47d1148532--------6ad89a42--------a422fdcdaca3305a26191895cfcdaa19f48898c9" +
            "--------034e94033304f6f93324b9c67cf944215e604eba72d2e951c9740963584aeabc1a41e097e880cfd2--------d28496e7e792a329303a65c4b0e0545af4cb0794----------------dffbb3b3" +
            "2c2a0f4b991fed23----------------260a4d20--------03031be3e2987ceff852db4c--------b426b668d3fecf9db5d629e910fb1b83--------5e1c0addaf4d40f8--------9cd96b30--------" +
            "--------c6ff157c9e592237--------0528734a1e69779dda1e3dabf778d9e765258a97e6039a843e4a47368fd34cf32cc15c261af41733452fb1a0--------a82bc43c------------------------" +
            "--------fae4eb620ba792b5dd1626ce4114030790991521--------b9aee0c906f5167b2a9fcfc4--------ccd31d91--------bd8913bc7d8fa6d625990d135f844e74--------22f530ed833cb884" +
            "--------48d871c4--------775c10e0e8dc0479----------------08d1b692bc320c14--------e8754892--------5c5b3df7d7329eb9580775601027dc18cfde78b425af0c59ed394ae4--------" +
            "ef830e9e08f280c0--------f68d5b57--------562f812db324d9efd375f324ee2b0841----------------c49a78f97f30a038d42265a8b36d8330--------33650a19----------------b52ee04d" +
            "242afbcdc23ce60bfa8e0517a8648b0c------------------------a2de76db824a3d7df2deae7f7351fa00d2870326------------------------d32dbd72----------------ba2b5ae53a8b48f9" +
            "--------067af695f086b635--------db470efed46b0ccd----------------21d77c68------------------------fcfcacaeab36c090f022dd6b--------335e5cb2--------697f602310f32420" +
            "----------------1c4b580d----------------61dd23e26a041c6f7d12bf27e9ee056fbca669c9682a08617e11d91c9741e2e81912d4da--------34335898--------------------------------";

    Vp9DecoderTest() {
        super(Vp9Sample.ALL, Vp9Sample.KEY_FRAMES, 5, Vp9Sample.UNUSED_FRAMES, 5);
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder() {
        return new Vp9Decoder();
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder(long maxPendingBytes) {
        return new Vp9Decoder(WebmColorInfo.UNKNOWN, maxPendingBytes);
    }

    /** The only tile starts behind the headers, which have 13 bytes. Its first bit has to be 0. */
    @Override
    protected void breakFrame(byte @NotNull [] packet) {
        packet[13] = (byte) 0xFF;
    }

    @Test
    void randomVideosMatchReferenceDecoder() throws Exception {
        this.assertRandomVideos(RandomVp9Stream::create, FIRST_SEED, RANDOM_VIDEOS);
    }

    @Test
    void aFewBytesCanNotShowAnEndlessNumberOfPictures() throws Exception {
        // Frame marker, profile 0 and show_existing_frame with the first slot
        byte[] packet = new BitWriter().write(2, 2).write(0, 2).write(true).write(0, 3).toBytes();
        try (VideoDecoder decoder = this.createDecoder()) {
            submit(decoder, Vp9Sample.INTER.packets().subList(0, 1));
            assertThrows(VideoFormatException.class, () -> {
                for (int i = 0; i < 5000; i++) decoder.submit(packet, 0, packet.length, 0L);
            });
            assertTrue(decoder.getPendingPictures() < 2000);
            decoder.reset();
            assertEquals(expected(Vp9Sample.INTER), decode(decoder, Vp9Sample.INTER.packets()));
        }
    }

    @Test
    void unsupportedVideosSayWhy() {
        this.assertProblem(Problem.CHROMA_FORMAT, "4:4:4", keyFrame(1, 0b00, 16));
        this.assertProblem(Problem.CHROMA_FORMAT, "4:4:0", keyFrame(1, 0b01, 16));
        this.assertProblem(Problem.CHROMA_FORMAT, "4:2:2", keyFrame(1, 0b10, 16));
        this.assertProblem(Problem.BIT_DEPTH, 10, keyFrame(2, 0, 16));
        this.assertProblem(Problem.RESOLUTION, 16384, keyFrame(0, 0, 16384));
    }

    /**
     * Writes the start of the header of a key frame (section 6.2 of the specification).
     *
     * @param subsampling subsampling_x and subsampling_y, only for profile 1.
     */
    private static byte[] keyFrame(int profile, int subsampling, int width) {
        BitWriter header = new BitWriter().write(2, 2).write(profile & 1, 1).write(profile >> 1, 1);
        // No show_existing_frame, key frame, shown, not error resilient, and the sync code
        header.write(0b0010, 4).write(0x498342, 24);
        if (profile == 2) header.write(false);
        // BT.601 with limited range
        header.write(1, 3).write(false);
        if (profile == 1) header.write(subsampling, 2).write(false);
        return header.write(width - 1, 16).write(15, 16).write(0, 32).write(0, 32).toBytes();
    }

}
