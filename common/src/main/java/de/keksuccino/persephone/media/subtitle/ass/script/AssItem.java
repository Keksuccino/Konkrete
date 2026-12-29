package de.keksuccino.persephone.media.subtitle.ass.script;

/**
 * A piece of an {@link AssLine}.
 */
public sealed interface AssItem permits AssText, AssDrawing, AssTag {
}
