/**
 * Decompresses Brotli, which {@linkplain de.keksuccino.persephone.file.woff2 WOFF2 fonts} are compressed with. {@link de.keksuccino.persephone.file.brotli.BrotliDecoder} is the only entrance.<br><br>
 *
 * It follows <a href="https://www.rfc-editor.org/rfc/rfc7932">RFC 7932</a>, and the names in the Javadocs come from there:
 * <ul>
 *     <li>{@link BitInput} reads the bits of the stream.</li>
 *     <li>{@link PrefixCodes} are the codes for literals, commands and distances. A part of a stream can have hundreds of them.</li>
 *     <li>{@link BlockSwitch} and {@link ContextMap} choose which one of these codes comes next.</li>
 *     <li>{@link BrotliDictionary} has the words that every stream can use without containing them.</li>
 * </ul>
 */
package de.keksuccino.persephone.file.brotli;
