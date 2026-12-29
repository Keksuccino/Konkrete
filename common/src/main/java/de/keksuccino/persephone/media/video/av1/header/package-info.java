/**
 * Parses the headers of AV1 video, which are everything except for the data of the tiles. Mods normally don't need these classes, because
 * {@link de.keksuccino.persephone.media.video.VideoDecoders} takes care of everything. Only code that works with
 * {@link de.keksuccino.persephone.media.video.av1.Av1Decoder} directly needs {@link SequenceHeaderParser} and {@link SequenceHeader}.
 *
 * <p>AV1 data is a list of OBUs (open bitstream units). A packet of the video file usually has all OBUs of one moment of the video, which is called a temporal unit. These
 * classes read them:</p>
 * <ol>
 *     <li>{@link ObuParser} finds the OBUs of a packet.</li>
 *     <li>{@link SequenceHeaderParser} reads the {@link SequenceHeader}, the settings that all frames share.</li>
 *     <li>{@link FrameHeaderParser} reads the {@link FrameHeader} of every frame. It calls {@link TileInfoParser}, {@link QuantizerParamsParser}, {@link FilterParamsParser},
 *     {@link GlobalMotionParser} and {@link FilmGrainParser} in the order of the bitstream. Later ones need the fields that earlier ones set.</li>
 *     <li>{@link TileGroupHeader} tells where the tiles are. The {@link de.keksuccino.persephone.media.video.av1.parse parser} reads them.</li>
 * </ol>
 *
 * <p>Important words:</p>
 * <ul>
 *     <li><b>Reference slots and reference frames:</b> The decoder keeps up to 8 decoded frames in slots. A frame can use up to 7 reference frames, LAST_FRAME (1) to
 *     ALTREF_FRAME (7), and its header tells in which slot each of them is. The header also tells which slots the new frame goes into afterwards.</li>
 *     <li><b>Primary reference frame:</b> the one of the reference frames that a frame takes over all kinds of settings from. Without one, everything starts with default
 *     values.</li>
 *     <li><b>Order hint:</b> the position of a frame in display order. Frames can be in the video in another order, because some of them need frames that get shown
 *     later.</li>
 *     <li><b>Quantizer:</b> how strongly the frame is compressed. The coefficients got divided by it, and the decoder multiplies them with it again. The higher it is, the
 *     more details are lost.</li>
 *     <li><b>Segments:</b> blocks can belong to one of up to 8 segments, which can have their own settings, for example another quantizer.</li>
 *     <li><b>Global motion:</b> one movement for the whole picture, for example because the camera turns. Blocks can use it instead of their own motion vector.</li>
 *     <li><b>Filters:</b> the deblocking filter (also called loop filter), CDEF and loop restoration run over the decoded pixels one after the other, to hide the traces of
 *     the compression.</li>
 *     <li><b>Super resolution:</b> the frame is coded with a smaller width, and the decoder stretches it before loop restoration.</li>
 *     <li><b>Film grain:</b> noise that gets added to the finished picture.</li>
 * </ul>
 */
package de.keksuccino.persephone.media.video.av1.header;
