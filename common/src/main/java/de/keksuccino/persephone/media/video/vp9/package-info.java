/**
 * Decodes VP9 videos. Other code only needs {@link de.keksuccino.persephone.media.video.vp9.Vp9Decoder}, everything else in here and in the packages below can change at any time. This page explains
 * how VP9 works, for everybody who has to maintain the decoder. All names and section numbers in these packages come from the VP9 bitstream specification.<br><br>
 *
 * A frame gets decoded in these steps. The first two happen on the thread that uses the decoder, all others on worker threads, for several frames at the same time.
 * <ol>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.header.Superframe} splits a packet of the video file into frames.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.header.FrameHeaderParser} reads the uncompressed header with the size and the settings of the frame. The frame gets its reference frames, and
 *     {@link de.keksuccino.persephone.media.video.vp9.frame.FrameHistory} connects it with everything else that it needs from the frames before it.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.header.CompressedHeader} reads which probabilities the frame changes. If the frame takes over
 *     something from the frames before it, this has to wait until they are parsed.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.parse.TileParser} reads the blocks, with one task per tile column. It writes them into a simpler list of numbers, see
 *     {@link de.keksuccino.persephone.media.video.vp9.parse.BlockCommands}.</li>
 *     <li>After the last tile, {@link de.keksuccino.persephone.media.video.vp9.entropy.ProbabilityAdaptation} adapts the probabilities for later frames.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.recon.SuperblockReconstructor} turns the numbers into pixels, with one task per row of superblocks. It first predicts a block, and then adds
 *     the residual. This starts while other rows still get parsed, and waits for the pixels of the reference frames.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.vp9.filter.LoopFilter} smooths the edges between the blocks, right behind the reconstruction.</li>
 * </ol>
 *
 * The parts of a picture:
 * <dl>
 *     <dt>Luma and chroma</dt>
 *     <dd>The brightness and the color of the pixels. There is one luma plane, and two chroma planes (U and V). In nearly all videos, they have half of its width and height (4:2:0). They can also
 *     have only half of the width (4:2:2) or the height (4:4:0), or the same size (4:4:4). See {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat}.</dd>
 *     <dt>Kernel</dt>
 *     <dd>A method that calculates pixels. All of them are behind interfaces like {@code recon.InterKernels}, with one implementation per size of a pixel in the memory. Everything else in the decoder
 *     is the same for all bit depths, and only knows the positions of the pixels.</dd>
 *     <dt>Superblock</dt>
 *     <dd>A square of 64x64 luma pixels. The picture consists of rows of them, and each one gets split into blocks of 4x4 to 64x64 pixels.</dd>
 *     <dt>miRow and miCol</dt>
 *     <dd>A position in units of 8 luma pixels. The width and height of the frame in this unit are miCols and miRows.</dd>
 *     <dt>Tile</dt>
 *     <dd>A rectangle of superblocks with its own data. Tiles next to each other are independent, so several threads can parse them. Tiles below each other aren't, so a tile column gets parsed as a
 *     whole.</dd>
 *     <dt>Segment</dt>
 *     <dd>A group of blocks with its own settings, for example another quality. Every block of a frame can belong to one of 8 segments, no matter where it is.</dd>
 * </dl>
 *
 * How a block gets its pixels:
 * <dl>
 *     <dt>Intra block</dt>
 *     <dd>Gets predicted from the pixels next to it in the same frame. Intra frames only have these blocks. The most important ones are key frames, where decoding can start.</dd>
 *     <dt>Inter block</dt>
 *     <dd>Gets copied from a reference frame. The motion vector tells how far away from its own position. Compound blocks use the average of two reference frames.</dd>
 *     <dt>Residual</dt>
 *     <dd>The difference between the prediction and the real pixels. It's stored in transform blocks of 4x4 to 32x32 pixels.</dd>
 *     <dt>Coefficient</dt>
 *     <dd>The numbers of a transform block. They aren't pixels but frequencies, because most of them are 0 then. The first one is called DC and changes all pixels in the same way, all others are
 *     called AC.</dd>
 *     <dt>Quantizer</dt>
 *     <dd>Coefficients get multiplied by this number. Large quantizers need less data, but the coefficients are less exact.</dd>
 * </dl>
 *
 * How frames depend on each other:
 * <dl>
 *     <dt>Reference slot</dt>
 *     <dd>One of 8 places for decoded frames that later frames can use. The header of a frame picks up to 3 slots as its reference frames, called LAST_FRAME, GOLDEN_FRAME and ALTREF_FRAME. It also
 *     tells which slots the frame itself gets stored in.</dd>
 *     <dt>Hidden frame</dt>
 *     <dd>Only gets decoded as a reference for other frames. It can be a picture from later in the video, so a reference frame isn't always older than the frame that uses it.</dd>
 *     <dt>Sign bias</dt>
 *     <dd>Tells the direction in time of a reference frame. If two of them have a different sign bias, one is from earlier and one from later in the video. That's needed for compound blocks, which
 *     always combine both directions. And a motion vector gets turned around when a block takes it over for a reference frame in the other direction.</dd>
 * </dl>
 *
 * How the numbers are stored, {@link de.keksuccino.persephone.media.video.vp9.entropy} has more about it:
 * <dl>
 *     <dt>Symbol</dt>
 *     <dd>A value in the data, like the mode of a block. Symbols that are more likely need fewer bits, so the decoder has to know the probabilities.</dd>
 *     <dt>Context</dt>
 *     <dd>A number that picks one of several probabilities for the same symbol. It mostly comes from the blocks above and on the left, because neighbor blocks are often similar.</dd>
 *     <dt>Token</dt>
 *     <dd>The symbol for the size of a coefficient. Large ones have extra bits behind it.</dd>
 *     <dt>Band</dt>
 *     <dd>The coefficients of a block are stored in a fixed order, normally from the top left to the bottom right. A band is a range in that order, and every band has its own probabilities.</dd>
 * </dl>
 */
package de.keksuccino.persephone.media.video.vp9;
