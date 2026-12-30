package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.Vp9Sample;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.FrameHistory;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeaderParser;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TileParserTest {

    /**
     * If the data of a tile ends too early, parsing has to fail in the first row that is incomplete, and not at the end of the tile. Other frames can already use the pixels of a row before that.
     * Tests that decode whole videos can miss it, because wrong pixels only show up if the threads run in a certain order.
     */
    @Test
    void rowsBehindTheEndOfTheDataNeverGetFinished() throws Exception {
        byte[] packet = Vp9Sample.KEY_FRAMES.packets().getFirst();
        TileParser parser = startFrame(packet, packet.length);
        assertDoesNotThrow(() -> parser.parseRow(new RowCommands(16)));
        assertDoesNotThrow(() -> parser.parseRow(new RowCommands(16)));

        TileParser brokenParser = startFrame(packet, 40);
        assertThrows(IllegalStateException.class, () -> brokenParser.parseRow(new RowCommands(16)));
    }

    /**
     * @param size How many bytes of the packet are there.
     */
    private static TileParser startFrame(byte[] packet, int size) throws Exception {
        FrameHeader header = new FrameHeaderParser().parse(packet, 0, packet.length, new Vp9Frame[8]);
        assertEquals(2, header.sb64Rows);
        DecodingFrame frame = new DecodingFrame();
        frame.header = header;
        frame.picture = new FramePool<>(Vp9Frame::new, 64).acquire(header.frameWidth, header.frameHeight, PixelFormat.YUV_420_8);
        frame.tiles.start(header);
        frame.tiles.parse(Arrays.copyOf(packet, size), header.compressedHeaderOffset + header.compressedHeaderSize, size);
        new FrameHistory().advance(frame);
        TileParser parser = new TileParser();
        frame.prepare(parser.decoder);
        parser.startTileColumn(frame, 0);
        return parser;
    }

}
