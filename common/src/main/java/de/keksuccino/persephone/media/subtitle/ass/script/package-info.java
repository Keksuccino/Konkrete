/**
 * Reads scripts in the formats Advanced SubStation Alpha (ASS) and SubStation Alpha (SSA), and compiles the text of their events. Nothing in here draws anything.
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssParser} makes an {@link de.keksuccino.persephone.media.subtitle.ass.script.AssScript} out of a file or a track of a video.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssEvents} finds the {@link de.keksuccino.persephone.media.subtitle.ass.script.AssEvent}s that are visible at a time.</li>
 *     <li>{@link de.keksuccino.persephone.media.subtitle.ass.script.AssLine} is the compiled text of an event, a list of {@link de.keksuccino.persephone.media.subtitle.ass.script.AssItem}s.</li>
 * </ul>
 *
 * There is no complete specification of these formats. What counts is how the common players understand broken values, because many scripts only look right with it.
 */
@ApiStatus.Internal
package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.ApiStatus;
