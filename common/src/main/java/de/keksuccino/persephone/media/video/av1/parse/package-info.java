/**
 * Parses the blocks of AV1 tiles into a command stream. Only for the decoder, everything in here can change at any time.
 *
 * <p>The parser reads the symbols of a tile (see {@link de.keksuccino.persephone.media.video.av1.entropy}) and works out what every block looks like. The
 * {@link de.keksuccino.persephone.media.video.av1.recon reconstruction} turns the result into pixels, on other threads and without knowing anything about symbols.</p>
 *
 * <p>Important words:</p>
 * <ul>
 *     <li><b>Tile:</b> a rectangular part of the frame that doesn't need anything from the other tiles for parsing, so every tile can have its own thread.</li>
 *     <li><b>Superblock:</b> a square of 64x64 or 128x128 luma pixels. Tiles are made of rows of superblocks. Every superblock gets split into smaller and smaller parts
 *     (partitions) until the blocks have the size that fits to the picture, down to 4x4.</li>
 *     <li><b>Block:</b> the pixels that share one prediction. Intra blocks get predicted from the pixels around them. Inter blocks get predicted from one or two other frames,
 *     the reference frames. With intra block copy, a block copies an earlier part of its own frame.</li>
 *     <li><b>Residual:</b> the difference between the prediction and the real pixels. It's split into transform blocks and stored as coefficients. A block with the skip flag
 *     has none.</li>
 *     <li><b>Context:</b> decides which probabilities a symbol has. It mostly depends on what the blocks above and on the left had, so many classes have to remember
 *     that.</li>
 *     <li><b>Segment:</b> a group of blocks with its own settings, for example another quantizer. A frame can have up to 8 of them.</li>
 *     <li><b>Motion vector:</b> where the pixels of an inter block are in the reference frame, relative to the position of the block. The bitstream only has a small
 *     difference to a predicted one, or no difference at all.</li>
 *     <li><b>Motion field:</b> the motion vectors of the reference frames, moved to the place where their pixels should be in the current frame. They help to predict the new
 *     ones.</li>
 *     <li><b>Local warp:</b> a prediction that can also turn and stretch the pixels, not only move them. The decoder estimates it from the motion vectors of the
 *     neighbors.</li>
 * </ul>
 *
 * <p>Positions and sizes with names like {@code miRow}, {@code miCol}, {@code width4} and {@code x4} are in units of 4 pixels.</p>
 *
 * <p>{@link TileParser} is the entry point. It goes through the partitions, and these steps follow for every block:</p>
 * <ol>
 *     <li>{@link SegmentIdParser} reads the segment, and the tile parser itself reads everything else that all kinds of blocks have, like the skip flag.</li>
 *     <li>{@link IntraModeParser} or {@link InterModeParser} reads the prediction. For inter blocks, {@link ReferenceFrameParser} reads the reference frames,
 *     {@link MvPredictor} predicts the motion vectors and {@link MotionVectorParser} reads the differences to them.</li>
 *     <li>{@link PaletteParser} reads the color of every pixel if the block has a palette, and {@link TransformSizeParser} the sizes of the transform blocks.</li>
 *     <li>{@link CommandWriter} writes all of that into the command stream, in the format of {@link BlockCommands}.</li>
 *     <li>{@link ResidualParser} reads the coefficients and writes them behind it.</li>
 *     <li>{@link BlockContexts} and {@link ModeInfoMap} remember the block for its neighbors, and {@link MotionField} for later frames.</li>
 * </ol>
 *
 * <p>All of them share a single {@link Block}, which has the values of the current block.</p>
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.video.av1.parse;

import org.jetbrains.annotations.ApiStatus;
