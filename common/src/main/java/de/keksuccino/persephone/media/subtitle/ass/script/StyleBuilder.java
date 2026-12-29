package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Collects the fields of a style and turns their values into the ones of {@link AssStyle}.
 */
final class StyleBuilder {

    /** SSA has only one alpha for the shadow. */
    private static final int SSA_SHADOW_ALPHA = 0x80;

    @Nullable
    private final ScriptVersion version;
    @Nullable
    private String name;
    @Nullable
    private String key;
    private String fontName = "Arial";
    private double fontSize;
    private int primaryColor;
    private int secondaryColor;
    private int borderColor;
    private int shadowColor;
    private int alpha;
    private boolean bold;
    private boolean italic;
    private boolean underline;
    private boolean strikeout;
    private double scaleX = 100.0;
    private double scaleY = 100.0;
    private double spacing;
    private double angle;
    private int borderStyle;
    private double border;
    private double shadow;
    private int alignment = 1;
    private int marginLeft;
    private int marginRight;
    private int marginVertical;
    private int encoding;

    StyleBuilder(@Nullable ScriptVersion version) {
        this.version = version;
    }

    /**
     * @param field Name of the field in lower case. Unknown ones get ignored.
     */
    void readField(@NotNull String field, @NotNull FieldReader reader) {
        switch (field) {
            case "name" -> {
                while ((reader.fieldStart < reader.fieldEnd) && (reader.data[reader.fieldStart] == '*')) reader.fieldStart++;
                this.name = reader.readText();
                this.key = StyleTable.getKey(reader.data, reader.fieldStart, reader.fieldEnd);
            }
            case "fontname" -> this.fontName = reader.readText();
            case "fontsize" -> this.fontSize = reader.readDouble();
            case "primarycolour" -> this.primaryColor = reader.readInt();
            case "secondarycolour" -> this.secondaryColor = reader.readInt();
            case "outlinecolour" -> this.borderColor = reader.readInt();
            case "backcolour" -> {
                this.shadowColor = reader.readInt();
                // Borders and shadows have the same color in SSA
                if (this.version == ScriptVersion.SSA) this.borderColor = this.shadowColor;
            }
            case "alphalevel" -> this.alpha = Math.max(0, Math.min(255, reader.readInt()));
            case "bold" -> this.bold = reader.readInt() != 0;
            case "italic" -> this.italic = reader.readInt() != 0;
            case "underline" -> this.underline = reader.readInt() != 0;
            case "strikeout" -> this.strikeout = reader.readInt() != 0;
            case "scalex" -> this.scaleX = reader.readDouble();
            case "scaley" -> this.scaleY = reader.readDouble();
            case "spacing" -> this.spacing = reader.readDouble();
            case "angle" -> this.angle = reader.readDouble();
            case "borderstyle" -> this.borderStyle = reader.readInt();
            case "outline" -> this.border = reader.readDouble();
            case "shadow" -> this.shadow = reader.readDouble();
            case "alignment" -> this.alignment = (this.version == ScriptVersion.ASS) ? fromNumberPad(reader.readInt()) : fromSsa(reader.readInt());
            case "marginl" -> this.marginLeft = reader.readInt();
            case "marginr" -> this.marginRight = reader.readInt();
            case "marginv" -> this.marginVertical = reader.readInt();
            case "encoding" -> this.encoding = reader.readInt();
            default -> {
            }
        }
    }

    /**
     * Negative numbers count like positive ones, and what is too large is at the top. 0 is in none of the columns, which looks like the left one.
     */
    private static int fromNumberPad(int value) {
        int number = (value == Integer.MIN_VALUE) ? 2 : Math.abs(value);
        if (number == 0) return 1;
        return (number <= 9) ? number : (7 + ((number - 1) % 3));
    }

    /**
     * SSA has bits: 1 to 3 is the column, 4 means at the top, 8 in the middle.
     */
    private static int fromSsa(int value) {
        // The original renderer understands these two that way
        if (value == 8) return 3;
        if (value == 4) return 6;
        int column = Math.max(1, value & 3);
        return switch (value & 12) {
            case 4 -> 6 + column;
            case 8 -> 3 + column;
            default -> column;
        };
    }

    /**
     * The name like {@link StyleTable} searches for it.
     */
    @NotNull
    String getKey(@NotNull String defaultName) {
        return ((this.key == null) || this.key.isEmpty()) ? defaultName : this.key;
    }

    @NotNull
    AssStyle build(@NotNull String defaultName) {
        String name = ((this.name == null) || this.name.isEmpty()) ? defaultName : this.name;
        if (this.version == ScriptVersion.SSA) {
            this.primaryColor = withAlpha(this.primaryColor, this.alpha);
            this.secondaryColor = withAlpha(this.secondaryColor, this.alpha);
            this.borderColor = withAlpha(this.borderColor, this.alpha);
            this.shadowColor = withAlpha(this.shadowColor, SSA_SHADOW_ALPHA);
        }
        return new AssStyle(name, this.fontName, this.fontSize, this.primaryColor, this.secondaryColor, this.borderColor, this.shadowColor, this.bold ? 700 : 400, this.italic, this.underline, this.strikeout, Math.max(0.0, this.scaleX) / 100.0, Math.max(0.0, this.scaleY) / 100.0, Math.max(0.0, this.spacing), this.angle, this.borderStyle, Math.max(0.0, this.border), Math.max(0.0, this.shadow), this.alignment, this.marginLeft, this.marginRight, this.marginVertical, this.encoding);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0xFFFFFF) | (alpha << 24);
    }

}
