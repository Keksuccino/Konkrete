package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    // The other chroma formats: the seeds of some videos, and their hashes like above. Most of the videos with 4:2:2 and 4:4:0 are broken, because these formats don't allow all block sizes
    private static final PixelFormat YUV_444 = new PixelFormat(8, 3, 0, 0);
    private static final PixelFormat YUV_422 = new PixelFormat(8, 3, 1, 0);
    private static final PixelFormat YUV_440 = new PixelFormat(8, 3, 0, 1);
    private static final int[] SEEDS_444 = {10, 13, 14, 16, 19, 22, 27, 30, 31, 33, 35, 39, 40, 41, 46, 48, 53, 55, 57, 62, 65, 69, 71, 74, 79, 81, 82, 86, 88, 89, 90, 91, 93, 95, 97, 99, 101, 105, 110, 111};
    private static final String VIDEOS_444 = "" +
            "127572d2a70cac6bdf52ddaa763a35b56f7428b635ecdadb8d88a317e8f913929e8f43bcac9530032325cbe93717a3c656a87ee798d38296e3be99ce5aa3e39d706f746dd7f0fdceff280ca33d49be0d" +
            "0d51b35f0907056da830e05f--------1c75ecee41ef739ff5b9550482e32dd2427ad6a7ae5d846c52f6d6b550481659c03b9fc1390dcb5b499754d90e681095dfb17eff0e850c32330aef5a180ce6d0";
    private static final int[] SEEDS_422 = {14, 35, 62, 65, 88, 89, 95, 121, 149, 200, 230, 235, 267, 286, 299, 304, 385, 398, 409, 419, 469, 502, 514, 516, 518, 540, 551, 577, 599, 689, 707, 708, 711, 720, 798, 811, 823, 849, 958, 998};
    private static final String VIDEOS_422 = "" +
            "d9b94795b5350af0e8686257427e002bbe0476976c094184ac6b3063c3f28a0b0a96beed435330a9886932358fa1c03e343c085b3ce866ed8ae87bce0b67fa920e5248daa96a025ac2ac664346ce4ae8" +
            "9e70d22ac78f50d7127b8c488da585757a9e53d8b59af9811084bc03abafd993518efd5e66f7e5f12ddc779efdd8a8bbd4637535cd5a3afa03387fbd1d5516b92c38cd78b7c7da4150c8dbef14efa75f";
    private static final int[] SEEDS_440 = {10, 16, 79, 91, 95, 121, 127, 149, 235, 257, 278, 286, 299, 304, 309, 311, 356, 385, 419, 451, 460, 503, 540, 599, 632, 648, 694, 796, 797, 798, 811, 823, 894, 933, 934, 964, 1037, 1046, 1059, 1069};
    private static final String VIDEOS_440 = "" +
            "0d801e28c8ed813f06609f288cfab4adcba3f34b9017502f7e368d80188e0fa58fa1c03ebdece4e5bf68f1f3d4d8694cef10959a1544d7610b347c18b85cb17b8a82619c14f17bc9d7e3cb36a1adee77" +
            "2586cd7c66e1696c3a00a775020ccd3f337f259f0741af8280d2b62a99ec08034c552edb4b4d3633934e468fe3987ce33a64e52502f128bf2e397b6098379adc577f6c696da99d35bd18ed4c47ab2d1f";
    /** Videos with 10 and 12 bits in all chroma formats. */
    private static final List<RandomVideos> MORE_BITS = List.of(
            new RandomVideos(new PixelFormat(10, 3, 1, 1), "0ad487aca4519bab4c9cee23c1fa076dda68e505d14387b4e950b9d7e779dc2103db8f31f9072da6", 1003, 1004, 1005, 1007, 1009, 1011, 1015, 1019, 1020, 1021),
            new RandomVideos(new PixelFormat(10, 3, 1, 0), "126b42417e7552cca6af521be8d4dc66894e5304", 3, 7, 8, 14, 28),
            new RandomVideos(new PixelFormat(10, 3, 0, 1), "89f8940e42b43110270355f9ffdc60e3063e5512", 0, 2, 7, 8, 16),
            new RandomVideos(new PixelFormat(10, 3, 0, 0), "872b45551cfd2569109e8ec19a49962d7022bcb7", 1003, 1005, 1007, 1011, 1012),
            new RandomVideos(new PixelFormat(12, 3, 1, 1), "cad889fe9ee800d75c81a2852bbada231f076681a8d7795af5d5b8261991c474d1b32068e941d035", 1003, 1004, 1005, 1007, 1009, 1011, 1015, 1019, 1020, 1021),
            new RandomVideos(new PixelFormat(12, 3, 1, 0), "a8afcfeeeaa4153b106edbeca47c336b5777b0cc", 3, 7, 8, 14, 28),
            new RandomVideos(new PixelFormat(12, 3, 0, 1), "5798163bff36d234471acf8ef622960ef09e8da4", 0, 2, 7, 8, 16),
            new RandomVideos(new PixelFormat(12, 3, 0, 0), "0e3e484ca59badbcd523dc99ff1e71d3b1b92ac4", 1003, 1005, 1007, 1011, 1012)
    );
    /** 4:2:2 with a block of 8x16 pixels, whose chroma blocks would have 4x16 pixels. */
    private static final int BROKEN_SEED_422 = 1;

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
        return new Vp9Decoder(ColorInfo.UNKNOWN, maxPendingBytes);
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
    void randomVideosWithOtherChromaFormatsMatchReferenceDecoder() throws Exception {
        this.assertRandomVideos(i -> RandomVp9Stream.create(SEEDS_444[(int) i], YUV_444), 0L, VIDEOS_444);
        this.assertRandomVideos(i -> RandomVp9Stream.create(SEEDS_422[(int) i], YUV_422), 0L, VIDEOS_422);
        this.assertRandomVideos(i -> RandomVp9Stream.create(SEEDS_440[(int) i], YUV_440), 0L, VIDEOS_440);
    }

    @Test
    void randomVideosWithMoreBitsMatchReferenceDecoder() throws Exception {
        for (RandomVideos videos : MORE_BITS) this.assertRandomVideos(i -> RandomVp9Stream.create(videos.seeds[(int) i], videos.format), 0L, videos.hashes);
    }

    @Test
    void blocksThatTheChromaFormatDoesNotAllowAreBroken() throws Exception {
        try (VideoDecoder decoder = this.createDecoder()) {
            assertSame(Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> decode(decoder, RandomVp9Stream.create(BROKEN_SEED_422, YUV_422))).getProblem());
        }
    }

    /**
     * The videos follow each other without a reset, so the frames and probabilities of the last one are still there.
     */
    @Test
    void everyKeyFrameCanHaveAnotherFormat() throws Exception {
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int i = 0; i < 5; i++) {
                assertHash(VIDEOS_444, i, decode(decoder, RandomVp9Stream.create(SEEDS_444[i], YUV_444)));
                assertEquals(expected(Vp9Sample.INTER), decode(decoder, Vp9Sample.INTER.packets()));
                assertHash(VIDEOS_422, i, decode(decoder, RandomVp9Stream.create(SEEDS_422[i], YUV_422)));
                assertHash(VIDEOS_440, i, decode(decoder, RandomVp9Stream.create(SEEDS_440[i], YUV_440)));
            }
        }
    }

    private static void assertHash(String hashes, int index, Result result) {
        assertEquals(hashes.substring(index * 8, (index + 1) * 8), result.md5().substring(0, 8));
    }

    /** That happens when the key frame between two videos gets lost. */
    @Test
    void framesCanNotUseReferencesWithAnotherFormat() throws Exception {
        List<byte[]> packets = Vp9Sample.INTER.packets();
        try (VideoDecoder decoder = this.createDecoder()) {
            submit(decoder, RandomVp9Stream.create(SEEDS_444[0], YUV_444).subList(0, 1));
            assertSame(Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> submit(decoder, packets.subList(1, 2))).getProblem());
            decoder.reset();
            assertEquals(expected(Vp9Sample.INTER), decode(decoder, packets));
        }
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
        this.assertProblem(Problem.RESOLUTION, 16384, new KeyFrameHeader().width(16384).toBytes());
    }

    /** The seeds of some videos, and their hashes one after the other, see {@link #assertRandomVideos}. */
    private record RandomVideos(@NotNull PixelFormat format, @NotNull String hashes, int @NotNull... seeds) {
    }

}
