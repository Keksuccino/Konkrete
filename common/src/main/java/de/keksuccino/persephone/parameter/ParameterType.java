package de.keksuccino.persephone.parameter;

import com.jayway.jsonpath.InvalidPathException;
import com.jayway.jsonpath.JsonPath;
import de.keksuccino.persephone.level.BlockCoordinates;
import de.keksuccino.persephone.math.MathExpression;
import de.keksuccino.persephone.nbt.NbtPaths;
import de.keksuccino.persephone.web.WebUrls;
import org.jetbrains.annotations.NotNull;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * What the value of a {@link Parameter} is. The type decides which control editors show for it, and which values {@link Parameter#isValid(String)} accepts.
 *
 * <p>It doesn't convert or reject anything, so the value still is a text and can be something that doesn't fit to the type. The code that reads it has to use the right method of
 * {@link ParameterValues}:</p>
 * <ul>
 *     <li>{@link #INTEGER}: {@code getInt} or {@code getLong}</li>
 *     <li>{@link #DECIMAL}: {@code getFloat} or {@code getDouble}</li>
 *     <li>{@link #BOOLEAN}: {@code getBoolean}</li>
 *     <li>{@link #CHOICE}: {@code getChoice}</li>
 *     <li>{@linkplain Parameter#isList() Lists}: {@code getStrings}, {@code getDoubles} or {@code getChoices}</li>
 *     <li>All others: {@code getString}. If the text has a syntax of its own, like a {@link #BLOCK_POS}, the code also has to parse it.</li>
 * </ul>
 */
public enum ParameterType {

    /** Any text. For everything that fits no other type. */
    TEXT(value -> true),
    BOOLEAN(value -> ParameterSyntax.parseBoolean(value) != null),
    /** A whole number without a decimal point, so {@code 5} is one, but {@code 5.0} isn't. Has to fit into an {@code int}, unless the parameter has a {@linkplain Parameter#getMin() limit} outside of that. */
    INTEGER(value -> ParameterSyntax.parseLong(value) != null),
    DECIMAL(value -> ParameterSyntax.parseDouble(value) != null),
    /** One of the {@link Parameter#getOptions() options}, in upper or lower case. {@link Parameter#isValid(String)} checks that. */
    CHOICE(value -> true),
    /** Something from the list of a {@link ParameterLookup}. Everything else is allowed too. */
    LOOKUP(value -> true),
    /** The address of a server, with or without port. */
    SERVER_ADDRESS(value -> true),
    /** The path of a local file or directory. */
    FILE(value -> true),
    /** A complete {@code http://} or {@code https://} link. */
    URL(value -> WebUrls.isWebUrl(value.strip())),
    /** Either {@link #FILE} or {@link #URL}. */
    FILE_OR_URL(value -> true),
    /** See {@link MathExpression}. */
    MATH_EXPRESSION(ParameterType::isMathExpression),
    REGEX(ParameterType::isRegex),
    JSON_PATH(ParameterType::isJsonPath),
    /** Like in {@code /data get}. */
    NBT_PATH(NbtPaths::isValid),
    /** Like in commands. Also the name or UUID of an entity. */
    ENTITY_SELECTOR(value -> true),
    /** Like in commands, see {@link BlockCoordinates} and {@link Parameter#allowsRelativeCoordinates()}. */
    BLOCK_POS(ParameterType::isBlockPos),
    /** Multiple entries with a key and a value, see {@link Parameter#getListFormat()}. */
    KEY_VALUE_LIST(value -> true);

    private final Predicate<String> syntax;

    ParameterType(@NotNull Predicate<String> syntax) {
        this.syntax = syntax;
    }

    /**
     * If there is nothing in the value. Whitespace is a normal text, and splitting a text at every space is a normal regular expression, so these two always have something in them.
     */
    boolean isEmpty(@NotNull String value) {
        return (this != TEXT) && (this != REGEX) && value.isBlank();
    }

    /**
     * Only checks the syntax, and not if something like the file or server exists. Too slow for every frame.
     *
     * @see Parameter#isValid(String)
     */
    boolean hasValidSyntax(@NotNull String value) {
        return this.syntax.test(value);
    }

    /**
     * If multiple values of this type can stand in a {@linkplain Parameter#isList() list}. That's only the case for types that normally have no commas in their values.
     */
    boolean canBeInList() {
        return switch (this) {
            case TEXT, INTEGER, DECIMAL, CHOICE, LOOKUP, SERVER_ADDRESS -> true;
            default -> false;
        };
    }

    private static boolean isMathExpression(@NotNull String value) {
        try {
            MathExpression.parse(value);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static boolean isRegex(@NotNull String value) {
        try {
            Pattern.compile(value);
            return true;
        } catch (PatternSyntaxException ex) {
            return false;
        }
    }

    private static boolean isJsonPath(@NotNull String value) {
        try {
            JsonPath.compile(value);
            return true;
        } catch (InvalidPathException | IllegalArgumentException ex) {
            return false;
        }
    }

    private static boolean isBlockPos(@NotNull String value) {
        try {
            BlockCoordinates.parse(value);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

}
