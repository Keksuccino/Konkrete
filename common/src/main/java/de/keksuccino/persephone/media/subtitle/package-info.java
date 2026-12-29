/**
 * Draws subtitles in pure Java, without native libraries and without anything of the game. {@code VideoPlayer} shows them on its own, so this is only needed for something else.
 *
 * <pre>{@code
 * try (SubtitleRenderer renderer = SubtitleRenderers.open(new FileByteSource(file), SubtitleOptions.DEFAULT)) {
 *     for (SubtitleImage image : renderer.render(timeInNanoseconds, new SubtitleCanvas(1920, 1080, 1920, 1080))) {
 *         // Draw image.pixels() at image.x() and image.y()
 *     }
 * }
 * }</pre>
 *
 * <table>
 *     <caption>Supported subtitles</caption>
 *     <tr><th></th><th>Files</th><th>Tracks in MKV</th><th>What they can do</th></tr>
 *     <tr><td>SRT</td><td>{@code .srt}</td><td>{@code S_TEXT/UTF8}</td><td>Text with bold, italic, underlined and colored parts</td></tr>
 *     <tr><td>ASS and SSA</td><td>{@code .ass}, {@code .ssa}</td><td>{@code S_TEXT/ASS}, {@code S_TEXT/SSA}</td><td>Everything: styles, positions, animations, karaoke, drawings, own fonts</td></tr>
 *     <tr><td>PGS</td><td>{@code .sup}</td><td>{@code S_HDMV/PGS}</td><td>The images of Blu-ray discs</td></tr>
 * </table>
 *
 * Text gets shaped and drawn without the help of the system, so it looks the same everywhere, as long as its fonts are there. They come from the script, the video, the system, and the ones of Persephone for everything else.
 */
package de.keksuccino.persephone.media.subtitle;
