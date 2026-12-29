package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The names of the fields in a {@code Format:} line, in lower case.
 */
record FormatLine(@NotNull List<String> fields) {

    static final FormatLine ASS_STYLES = FormatLine.of("name", "fontname", "fontsize", "primarycolour", "secondarycolour", "outlinecolour", "backcolour", "bold", "italic", "underline", "strikeout", "scalex", "scaley", "spacing", "angle", "borderstyle", "outline", "shadow", "alignment", "marginl", "marginr", "marginv", "encoding");
    static final FormatLine SSA_STYLES = FormatLine.of("name", "fontname", "fontsize", "primarycolour", "secondarycolour", "tertiarycolour", "backcolour", "bold", "italic", "borderstyle", "outline", "shadow", "alignment", "marginl", "marginr", "marginv", "alphalevel", "encoding");
    static final FormatLine ASS_EVENTS = FormatLine.of("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text");
    static final FormatLine SSA_EVENTS = FormatLine.of("marked", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text");

    private static FormatLine of(String... fields) {
        return new FormatLine(List.of(fields));
    }

    @NotNull
    static FormatLine parse(byte @NotNull [] data, int position, int end) {
        List<String> fields = new ArrayList<>();
        FieldReader reader = new FieldReader(data, position, end);
        while (reader.next()) {
            reader.fieldEnd = FieldReader.trimEnd(data, reader.fieldStart, reader.fieldEnd);
            String field = reader.readText().toLowerCase(Locale.ROOT);
            // Both names are common for the same thing
            fields.add(field.equals("actor") ? "name" : field);
        }
        return new FormatLine(fields);
    }

}
