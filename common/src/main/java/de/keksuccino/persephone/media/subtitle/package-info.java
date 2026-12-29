/**
 * Draws subtitles in pure Java, without native libraries and without anything of the game. {@link de.keksuccino.persephone.media.video.player.VideoPlayer} shows subtitles on its own, so this package
 * is only needed to draw them for something else.
 *
 * <pre>{@code
 * // Once, but not on the render thread, because this reads the whole file
 * SubtitleRenderer renderer = SubtitleRenderers.open(new FileByteSource(file), SubtitleOptions.DEFAULT);
 *
 * // For every new time
 * for (SubtitleImage image : renderer.render(timeInNanoseconds, new SubtitleCanvas(1920, 1080, 1920, 1080))) {
 *     // Draw image.pixels() at image.x() and image.y()
 * }
 *
 * // When nobody needs the subtitles anymore
 * renderer.close();
 * }</pre>
 * <ul>
 *     <li><b>Keep the renderer open as long as the subtitles are needed.</b> A new one for every frame would read the file and draw everything again each time.</li>
 *     <li>The pixels of the images only stay valid for a short time, see {@link SubtitleRenderer#render(long, SubtitleCanvas)}.</li>
 *     <li>Drawing sometimes has to wait for a font on the drive, so a background thread is best. Only one thread at a time can use a renderer.</li>
 *     <li>For a subtitle track inside of an MKV file, {@link SubtitleRenderers#create} makes the renderer, and {@link SubtitleRenderer#add} gives it the packets. Subtitle tracks in MP4 files don't
 *     work.</li>
 * </ul>
 *
 * <table>
 *     <caption>Supported subtitles</caption>
 *     <tr><th></th><th>Files</th><th>Tracks in MKV</th><th>What they can do</th></tr>
 *     <tr><td>SRT</td><td>{@code .srt}</td><td>{@code S_TEXT/UTF8}</td><td>Text with bold, italic, underlined and colored parts</td></tr>
 *     <tr><td>ASS and SSA</td><td>{@code .ass}, {@code .ssa}</td><td>{@code S_TEXT/ASS}, {@code S_TEXT/SSA}</td><td>Everything: styles, positions, animations, karaoke, drawings, own fonts</td></tr>
 *     <tr><td>PGS</td><td>{@code .sup}</td><td>{@code S_HDMV/PGS}</td><td>The images of Blu-ray discs</td></tr>
 * </table>
 *
 * Text gets shaped and drawn without the help of the system, so it looks the same everywhere, as long as its fonts are there. They come from the script, the video or the computer, and the Noto fonts
 * of Persephone replace the missing ones.
 */
package de.keksuccino.persephone.media.subtitle;
