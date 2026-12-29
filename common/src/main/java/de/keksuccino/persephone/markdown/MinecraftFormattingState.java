package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.text.CustomFormattingCode;
import de.keksuccino.persephone.text.CustomFormattingCodes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the formatting codes of Minecraft, like {@code §a} or {@code &l}, did to the text so far. It stays separate from the formats of Markdown, so codes that reset something never end those.
 *
 * <p>The codes of Minecraft work like everywhere else inside of the vanilla style, so colors turn off the decorations in front of them. {@link CustomFormattingCodes} stay separate from that as well:
 * they keep the decorations of Minecraft's codes, and {@code §r} only resets the codes of Minecraft and goes back to the last custom one.</p>
 */
final class MinecraftFormattingState {

    static final MinecraftFormattingState EMPTY = new MinecraftFormattingState(Style.EMPTY, null, ColorSource.NONE);

    private final Style vanillaStyle;
    /** What the last custom code does to text without any other formatting. */
    @Nullable
    private final Style customStyle;
    private final ColorSource colorSource;

    private MinecraftFormattingState(@NotNull Style vanillaStyle, @Nullable Style customStyle, @NotNull ColorSource colorSource) {
        this.vanillaStyle = vanillaStyle;
        this.customStyle = customStyle;
        this.colorSource = colorSource;
    }

    @Nullable
    static ChatFormatting getSectionFormattingAt(@NotNull String text, int prefixIndex) {
        return hasPrefixAndCode(text, prefixIndex, ChatFormatting.PREFIX_CODE) ? ChatFormatting.getByCode(text.charAt(prefixIndex + 1)) : null;
    }

    /**
     * Only finds lower case codes, so names like {@code R&B} stay the way they are.
     */
    @Nullable
    static ChatFormatting getAmpersandFormattingAt(@NotNull String text, int prefixIndex) {
        if (!hasPrefixAndCode(text, prefixIndex, '&')) return null;
        char code = text.charAt(prefixIndex + 1);
        return (code == Character.toLowerCase(code)) ? ChatFormatting.getByCode(code) : null;
    }

    @Nullable
    static CustomFormattingCode getCustomFormattingAt(@NotNull String text, int prefixIndex) {
        return hasPrefixAndCode(text, prefixIndex, ChatFormatting.PREFIX_CODE) ? CustomFormattingCodes.get(text.charAt(prefixIndex + 1)) : null;
    }

    private static boolean hasPrefixAndCode(@NotNull String text, int prefixIndex, char prefix) {
        return (prefixIndex >= 0) && ((prefixIndex + 1) < text.length()) && (text.charAt(prefixIndex) == prefix);
    }

    @NotNull
    MinecraftFormattingState apply(@NotNull ChatFormatting formatting) {
        Style newVanillaStyle = this.vanillaStyle.applyLegacyFormat(formatting);
        ColorSource newColorSource = this.colorSource;
        if (formatting == ChatFormatting.RESET) {
            newColorSource = (this.customStyle != null) ? ColorSource.CUSTOM : ColorSource.NONE;
        } else if (TextColor.fromLegacyFormat(formatting) != null) {
            newColorSource = ColorSource.VANILLA;
        }
        if (newVanillaStyle.isEmpty() && (this.customStyle == null)) return EMPTY;
        return new MinecraftFormattingState(newVanillaStyle, this.customStyle, newColorSource);
    }

    @NotNull
    MinecraftFormattingState apply(@NotNull CustomFormattingCode code) {
        return new MinecraftFormattingState(this.vanillaStyle, code.style().apply(Style.EMPTY), ColorSource.CUSTOM);
    }

    /**
     * Adds everything the codes turned on to the style. What they turned off only counts for other codes, so Markdown formats stay.
     */
    @NotNull
    Style applyTo(@NotNull Style markdownStyle) {
        if (this == EMPTY) return markdownStyle;
        Style combined = markdownStyle;
        if ((this.customStyle != null) && (this.colorSource == ColorSource.CUSTOM)) {
            combined = addDecorations(addColor(combined, this.customStyle), this.customStyle);
            if (this.customStyle.getShadowColor() != null) combined = combined.withShadowColor(this.customStyle.getShadowColor());
            if (!this.customStyle.getFont().equals(Style.EMPTY.getFont())) combined = combined.withFont(this.customStyle.getFont());
        } else if (this.colorSource == ColorSource.VANILLA) {
            combined = addColor(combined, this.vanillaStyle);
        }
        return addDecorations(combined, this.vanillaStyle);
    }

    @NotNull
    private static Style addColor(@NotNull Style style, @NotNull Style added) {
        return (added.getColor() != null) ? style.withColor(added.getColor()) : style;
    }

    @NotNull
    private static Style addDecorations(@NotNull Style style, @NotNull Style added) {
        if (added.isBold()) style = style.withBold(true);
        if (added.isItalic()) style = style.withItalic(true);
        if (added.isUnderlined()) style = style.withUnderlined(true);
        if (added.isStrikethrough()) style = style.withStrikethrough(true);
        if (added.isObfuscated()) style = style.withObfuscated(true);
        return style;
    }

    private enum ColorSource {
        NONE,
        VANILLA,
        CUSTOM
    }

}
