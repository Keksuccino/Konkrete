package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Something with a layout of its own that has a place in a line like a single character.
 */
final class InlineObject {

    /** The normal text of a ruby, or characters that stand next to each other in vertical text. */
    final InlineContent text;
    /** The small text of a ruby. NULL for combined characters. */
    @Nullable
    final InlineContent annotation;
    /** The element of the small text. */
    @Nullable
    final CueNode annotationElement;
    /** The result of the shaper for both. */
    ShapedText shapedText;
    ShapedText shapedAnnotation;
    /** How much space the small text needs above and below its own baseline. {@link LineMetrics} sets it. */
    int annotationAscent;
    int annotationDescent;

    InlineObject(@NotNull InlineContent text, @Nullable InlineContent annotation, @Nullable CueNode annotationElement) {
        this.text = text;
        this.annotation = annotation;
        this.annotationElement = annotationElement;
    }

    boolean isRuby() {
        return this.annotation != null;
    }

    double getTextWidth() {
        return this.shapedText.getWidth(0, this.shapedText.length);
    }

    double getAnnotationWidth() {
        return this.shapedAnnotation.getWidth(0, this.shapedAnnotation.length);
    }

}
