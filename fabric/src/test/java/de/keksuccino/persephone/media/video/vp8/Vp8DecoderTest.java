package de.keksuccino.persephone.media.video.vp8;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.vpx.BoolEncoder;
import de.keksuccino.persephone.media.video.webm.WebmColorInfo;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Vp8DecoderTest extends VideoDecoderTest {

    /** For the seeds from 0, see {@link #assertRandomVideos}. */
    private static final String RANDOM_VIDEOS = "" +
            "d754756bfad723a43d965eca--------bbaf102eb97889e1ab90a99c2be8317998ead257f397a70d3b03282513fd61280cb277ca00a57074c33c328b1f7abfd1d017118531011f5552f0afbaca596c62" +
            "179fdb5c82a20eb5f35b7d203df5ff0323f0ad68a2a28c8ce728a9b9c258084e7d3ae95f01a91b46--------8d1767484c0fb53d35ec296346327d2aeb09a0c9df5e7f24c6e761e8cba337f92a2ee697" +
            "9192fe86b7f9316fca0dc427919f53d3df79901f19bab91960fde1d7f55e70d137ce39dce9b523d5--------6e83bd9932ccc36a461804d8e992d84f--------dc9b6631c12f40559d9034ada6082a3f" +
            "0807f0d83d7a44c0----------------0cd590420d9719f378ac7d36db9a5457e6d6ab578e8e841d--------ffc383d1--------7aa2d31f46b84901--------90540a4c5ba272a34203b6ce--------" +
            "345c9d0b54e29dd327b480de70ac4690e8e04ab82973ed3f--------3f7064340b8dea1956aad13984e0a6915d5f0876--------9e9b209ebe02829739f0de215ae210e35bedada1a935cf2df6c55fdf" +
            "17b613418bdb3f9f--------c81fda7ca6009459ce418205bc3a6b73d1f69c3679fb5afbe20963b31b5c1626d148a8586028726fc4de461beacd8c75f757e0607ea7ee49af70ad30f26ef997028d32d0" +
            "ec88909d917fa056d79a4664617031eb6ce78bfc9e953ac151d535224fbf64f7--------418ffc6d923defa69660deb7307d88f675132d3eff2344d6--------30a2ce1d53d2a7ae08ff0ea57fa801e4" +
            "8ef9fa1dc3718851864e95644799d4aca2ffe61fe8a38f3a----------------e1e4d196--------13d931e33b8dc0669399f111c185a45cc8877245--------30e1b6cc21aadfb183c6cc1ef97044f7" +
            "--------18955feb3d56b4c06c4fedc3ffca1fca16ec38e65f748848e68de833025151bd3030c175bf5f83646dc025d020ab5bdc744ab31e0957c7748f1184fc9ed2823503897977a5e0030a880afaec" +
            "b4fee5af014125d59cb65b877c3b3541aa5b360567cfb201dba88cc6--------5bb592a07f74afd88824f155ae21f5da635f948e86dead725fd6747ad6c5b5be46f286282a8380eb8a7bdd5be2880586" +
            "72deead7ab1314f7bde4854ac23979ff24f8a40007f1312ea145dfc0fca46b70369e210544a8f0233ab3122f385967e44574c8934a9a0d2a8fccecf7b43b193ff08ab51e24a864d73b6be7077d53fe37" +
            "120692f032c3c6b143869582--------a2dc475db501542d85ada34cc1cb6eee4da5f24bacc8726b8333d587efd9306c75ae00ad9354a0e8262d3330f3e9fc9b5f08450dbee0abc9--------549a638c" +
            "d3d9afe1----------------8e07312f--------095613cf01a5ae631f229e16f0ecb23b5e7c959655ad73f338908ff0d082c95f5b051afaf1c6e2a0c635640b3ff2208099d8a91cd8d403702379dddf" +
            "ead88b3c--------d48e5fdf8e4fcc42e39eb496d3960110--------8078b303114cb90e6c73d9fcd0a570914086325ffdbea7c67101347f42b7b8831c1e38198a4086e2--------61979f20--------" +
            "5ea5bedac355de9e8675028ce098cc1f7a56bdda3619236da75630b7d6aa82d5d3fa0337eda6e2a1fc7f3fcb7429869a--------6f9fb89e2aad5a9d4540d808a1641c9df7e8635deb863b947a05207a";

    Vp8DecoderTest() {
        super(Vp8Sample.ALL, Vp8Sample.KEY_FRAMES, 5, Vp8Sample.UNUSED_FRAMES, 7);
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder() {
        return new Vp8Decoder();
    }

    @Override
    @NotNull
    protected VideoDecoder createDecoder(long maxPendingBytes) {
        return new Vp8Decoder(WebmColorInfo.UNKNOWN, maxPendingBytes);
    }

    /** Makes the first partition longer than the packet. Everything behind the header is valid, no matter what it is. */
    @Override
    protected void breakFrame(byte @NotNull [] packet) {
        packet[2] = (byte) 0xFF;
    }

    @Test
    void randomVideosMatchReferenceDecoder() throws Exception {
        this.assertRandomVideos(RandomVp8Stream::create, 0, RANDOM_VIDEOS);
    }

    /** The size of the last partition isn't stored, it gets what is left. That can be nothing if no macroblock has coefficients. */
    @Test
    void onlyTheLastPartitionCanBeEmpty() throws Exception {
        for (int[] sizes : new int[][]{{0}, {1, 0}}) {
            List<byte[]> packets = new ArrayList<>(Vp8Sample.KEY_FRAMES.packets());
            packets.add(1, createHiddenCopy(packets.getFirst(), sizes));
            try (VideoDecoder decoder = this.createDecoder()) {
                assertEquals(expected(Vp8Sample.KEY_FRAMES), decode(decoder, packets));
            }
        }
        byte[] keyFrame = Vp8Sample.KEY_FRAMES.packets().getFirst();
        try (VideoDecoder decoder = this.createDecoder()) {
            assertThrows(VideoFormatException.class, () -> submit(decoder, List.of(keyFrame, createHiddenCopy(keyFrame, 0, 1))));
        }
    }

    /**
     * Creates a frame that copies the last one without changing anything else. It doesn't get shown.
     *
     * @param partitionSizes 1, 2, 4 or 8 sizes. All bytes of the partitions are 0.
     */
    private static byte[] createHiddenCopy(byte[] keyFrame, int... partitionSizes) {
        BoolEncoder encoder = new BoolEncoder();
        // No segments, no loop filter
        encoder.writeLiteral(0, 1 + 1 + 6 + 3 + 1);
        encoder.writeLiteral(Integer.numberOfTrailingZeros(partitionSizes.length), 2);
        // Quantizers, and golden and altref stay as they are
        encoder.writeLiteral(0, 7 + 5 + 2 + 2 + 2 + 2);
        // Keeps the probabilities and replaces the last frame
        encoder.writeLiteral(3, 2);
        for (byte probability : Vp8Tables.COEFFICIENT_UPDATE_PROBABILITIES) encoder.write(false, probability & 0xFF);
        encoder.writeBit(true);
        // The probabilities for skipping, for inter prediction and for the reference frames
        for (int i = 0; i < 4; i++) encoder.writeLiteral(128, 8);
        encoder.writeLiteral(0, 2);
        for (byte probability : Vp8Tables.MV_UPDATE_PROBABILITIES) encoder.write(false, probability & 0xFF);
        int columns = (getSize(keyFrame, 6) + 15) >> 4;
        int rows = (getSize(keyFrame, 8) + 15) >> 4;
        for (int i = 0; i < (rows * columns); i++) {
            // Skipped, inter prediction, from the last frame
            encoder.writeLiteral(6, 3);
            // The weight of the neighbors that have inter prediction: 2 for above and left, 1 for above left
            boolean above = i >= columns;
            boolean left = (i % columns) != 0;
            int weight = (above ? 2 : 0) + (left ? 2 : 0) + ((above && left) ? 1 : 0);
            encoder.write(false, Vp8Tables.MV_MODE_CONTEXTS[weight * 4] & 0xFF);
        }
        byte[] header = encoder.finish();
        int tableSize = (partitionSizes.length - 1) * 3;
        byte[] frame = new byte[3 + header.length + tableSize + Arrays.stream(partitionSizes).sum()];
        writeSize(frame, 0, 1 | (header.length << 5));
        System.arraycopy(header, 0, frame, 3, header.length);
        for (int i = 0; i < (partitionSizes.length - 1); i++) writeSize(frame, 3 + header.length + (i * 3), partitionSizes[i]);
        return frame;
    }

    private static int getSize(byte[] keyFrame, int offset) {
        return (keyFrame[offset] & 0xFF) | ((keyFrame[offset + 1] & 0x3F) << 8);
    }

    private static void writeSize(byte[] target, int offset, int value) {
        for (int i = 0; i < 3; i++) target[offset + i] = (byte) (value >> (i * 8));
    }

    @Test
    void unsupportedVideosSayWhy() {
        // The header of a key frame with 16383x16 pixels
        this.assertProblem(Problem.RESOLUTION, 16383, new byte[]{0x10, 0, 0, (byte) 0x9D, 0x01, 0x2A, (byte) 0xFF, 0x3F, 16, 0, 0, 0});
    }

}
