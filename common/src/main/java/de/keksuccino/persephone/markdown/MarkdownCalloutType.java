package de.keksuccino.persephone.markdown;

import org.jetbrains.annotations.NotNull;

/**
 * The types of callouts, which are quotes that start with a marker line like {@code > [!NOTE]}. The name of a type is what the marker holds, in any case.
 */
public enum MarkdownCalloutType {

    NOTE("persephone.markdown.callout.note"),
    TIP("persephone.markdown.callout.tip"),
    IMPORTANT("persephone.markdown.callout.important"),
    WARNING("persephone.markdown.callout.warning"),
    CAUTION("persephone.markdown.callout.caution");

    private final String labelKey;

    MarkdownCalloutType(@NotNull String labelKey) {
        this.labelKey = labelKey;
    }

    /**
     * The translation key of the text the callout starts with.
     */
    @NotNull
    public String getLabelKey() {
        return this.labelKey;
    }

}
