/**
 * Reads WOFF2 fonts. {@link de.keksuccino.persephone.file.woff2.Woff2Reader} is the only entrance.<br><br>
 *
 * The way from a file to a normal font:
 * <ol>
 *     <li>The header has a list of all tables, which become {@link Woff2Table}s. In collections, several fonts can share the same ones.</li>
 *     <li>Everything behind the header is a single Brotli stream, see {@link de.keksuccino.persephone.file.brotli.BrotliDecoder}. It contains all tables after each other.</li>
 *     <li>Most tables only get copied into the {@link FontWriter}. The {@link GlyphRestorer} turns the outlines back into their normal format, and the reader does the same with the widths of the glyphs.</li>
 *     <li>At the end, the reader writes the directory of the normal font with all sizes and checksums.</li>
 * </ol>
 *
 * To make such a file for Persephone, use fontTools: {@code fonttools ttLib.woff2 compress --hmtx-transform font.ttf}. It keeps the complete look of the font, all characters and all features.
 */
package de.keksuccino.persephone.file.woff2;
