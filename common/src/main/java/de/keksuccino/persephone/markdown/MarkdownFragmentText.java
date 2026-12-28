package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption.ColorOption;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the formats of a fragment into the text and the style that get measured and drawn for it.
 */
final class MarkdownFragmentText {

    private static final int STATE_LINE_END = 1;
    private static final int STATE_LINK_HOVERED = 2;

    private MarkdownFragmentText() {
    }

    /**
     * What happens to the space at the end of a fragment. At the end of lined text, a line below or through it would look ugly.
     */
    enum TrailingSpace {

        /** It is a part of the text, or there is none. */
        KEEP,
        /** The render line ends behind it, so it gets left out. */
        REMOVE,
        /** It gets drawn without the lines of the text in front of it. */
        SEPARATE

    }

    @NotNull
    static TrailingSpace getTrailingSpace(@NotNull MarkdownTextFragment fragment) {
        if (!fragment.hasLinedText() || !fragment.text.endsWith(" ")) return TrailingSpace.KEEP;
        if (fragment.naturalLineBreakAfter || fragment.autoLineBreakAfter) return TrailingSpace.REMOVE;
        boolean end = (fragment.link != null) ? (fragment.link.fragments.getLast().getLastPiece() == fragment) : (fragment.strikethroughEnd || fragment.underlineEnd);
        return end ? TrailingSpace.SEPARATE : TrailingSpace.KEEP;
    }

    /**
     * Returns a number that changes with everything outside of the fragment that its component gets built from. Only lined text gets built differently at the end of a line, and only links when they are hovered.
     */
    static int getState(@NotNull MarkdownTextFragment fragment) {
        if (!fragment.hasLinedText()) return 0;
        int state = (fragment.naturalLineBreakAfter || fragment.autoLineBreakAfter) ? STATE_LINE_END : 0;
        return ((fragment.link != null) && fragment.link.isHovered()) ? (state | STATE_LINK_HOVERED) : state;
    }

    @NotNull
    static Component buildComponent(@NotNull MarkdownTextFragment fragment) {
        TrailingSpace trailingSpace = getTrailingSpace(fragment);
        return fragment.renderer.textFont.component(buildStyle(fragment, false), buildText(fragment, trailingSpace), trailingSpace == TrailingSpace.SEPARATE);
    }

    @NotNull
    static String buildText(@NotNull MarkdownTextFragment fragment, @NotNull TrailingSpace trailingSpace) {
        // The fragment of the marker line of a callout has no text and shows the label of the callout
        String text = (fragment.calloutMarker && (fragment.quote != null) && (fragment.quote.calloutType != null)) ? MarkdownCalloutPainter.getLabel(fragment.quote.calloutType) : fragment.text;
        if (trailingSpace != TrailingSpace.KEEP) text = text.substring(0, text.length() - 1);
        return fragment.renderer.applyTextCase(text);
    }

    /**
     * Returns only what the text itself says about the fragment, without anything a style adds to it.
     */
    @NotNull
    static Style buildTypedStyle(@NotNull MarkdownTextFragment fragment) {
        Style style = Style.EMPTY;
        if (!fragment.plainText && (fragment.code == null)) {
            if (fragment.font != null) style = style.withFont(new FontDescription.Resource(fragment.font));
            if (fragment.italic) style = style.withItalic(true);
            if (fragment.bold) style = style.withBold(true);
            if (fragment.strikethrough) style = style.withStrikethrough(true);
            if (fragment.underlined) style = style.withUnderlined(true);
            if (fragment.textColor != null) style = style.withColor(fragment.textColor.argb());
        }
        return fragment.minecraftFormatting.applyTo(style);
    }

    /**
     * @param forMeasuring Leaves out the lines of underlined and struck through text, so words with and without them share their measured width.
     */
    @NotNull
    static Style buildStyle(@NotNull MarkdownTextFragment fragment, boolean forMeasuring) {
        MarkdownStyle options = fragment.renderer.style;
        Style style;
        if (fragment.plainText) {
            style = Style.EMPTY;
        } else if (fragment.code != null) {
            // Code shows its text as it is, in the color and the font the style gives it
            ColorOption color = fragment.code.block ? options.codeBlockTextColor : options.inlineCodeTextColor;
            style = fragment.renderer.textFont.withCodeFont(color.isSet() ? Style.EMPTY.withColor(color.argb()) : Style.EMPTY);
        } else {
            style = buildFormattedStyle(fragment, options, forMeasuring);
        }
        // The formatting codes of Minecraft work everywhere, also in plain text and code
        style = fragment.minecraftFormatting.applyTo(style);
        return (fragment.link != null) ? applyLink(style, fragment, options) : style;
    }

    @NotNull
    private static Style buildFormattedStyle(@NotNull MarkdownTextFragment fragment, @NotNull MarkdownStyle options, boolean forMeasuring) {
        Style style = Style.EMPTY;
        if (fragment.font != null) style = style.withFont(new FontDescription.Resource(fragment.font));
        if (fragment.italic) style = style.withItalic(true);
        if (fragment.bold) style = style.withBold(true);
        if (fragment.strikethrough && !forMeasuring && !MarkdownStrikethroughPainter.drawsLine(fragment)) style = style.withStrikethrough(true);
        if (fragment.underlined && !forMeasuring) style = style.withUnderlined(true);
        if (fragment.quote != null) {
            // The text of a callout can have a color of its own
            boolean calloutColor = (fragment.quote.calloutType != null) && options.calloutTextColor.isSet();
            style = style.withColor(calloutColor ? options.calloutTextColor.argb() : options.quoteTextColor.argb());
            if (options.quoteItalic.get()) style = style.withItalic(true);
        }
        if (fragment.calloutMarker) {
            // The label of a callout
            MarkdownStyle.Callout callout = MarkdownCalloutPainter.getCallout(fragment.renderer, fragment.quote);
            if (callout != null) style = style.withColor(callout.color.argb());
            if (options.calloutLabelBold.get()) style = style.withBold(true);
        } else if (fragment.headlineLevel != 0) {
            MarkdownStyle.Headline headline = options.headline(fragment.headlineLevel);
            if (headline.bold.get()) style = style.withBold(true);
            if (headline.color.isSet()) style = style.withColor(headline.color.argb());
        } else if (fragment.bold && options.boldTextColor.isSet()) {
            style = style.withColor(options.boldTextColor.argb());
        }
        if (fragment.tableHeader && options.tableShowHeader.get()) {
            if (options.tableHeaderBold.get()) style = style.withBold(true);
            if (options.tableHeaderTextColor.isSet()) style = style.withColor(options.tableHeaderTextColor.argb());
        }
        if (fragment.textColor != null) style = style.withColor(fragment.textColor.argb());
        return style;
    }

    /**
     * Gives the text the color of its link, and its underline if that is part of the text (see {@link MarkdownLinkPainter}).
     */
    @NotNull
    private static Style applyLink(@NotNull Style style, @NotNull MarkdownTextFragment fragment, @NotNull MarkdownStyle options) {
        ColorOption color = switch (fragment.link.type) {
            case URL -> options.hyperlinkColor;
            case CLICK_EVENT -> options.clickEventColor;
            case HOVER_EVENT -> options.hoverEventColor;
        };
        boolean hovered = fragment.link.isHovered();
        style = style.withColor((hovered && options.linkHoverColor.isSet()) ? options.linkHoverColor.argb() : color.argb());
        boolean underlinedByText = !options.linkUnderlineColor.isSet() && MarkdownLinkPainter.isUnderlined(fragment);
        return underlinedByText ? style.withUnderlined(true) : style;
    }

}
